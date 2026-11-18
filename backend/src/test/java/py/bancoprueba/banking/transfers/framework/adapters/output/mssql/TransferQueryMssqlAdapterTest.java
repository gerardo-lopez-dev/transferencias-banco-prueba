package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.support.LedgerFixtures;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferQueryOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Paged;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * The two lists of transfers (D6) against a real SQL Server: order, offset pagination, ownership and the edges of the
 * window. Rolls back at the end of each test. The recent list is global, so the window starts in the year 2099, far
 * after any other test data: only this test's rows are inside it.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class TransferQueryMssqlAdapterTest {

	private static final Instant SINCE = Instant.parse("2099-06-01T00:00:00Z");

	private static final Duration BIG_WINDOW = Duration.ofDays(36500);

	@Autowired
	private TransferOutputPort transfers;

	@Autowired
	private TransferQueryOutputPort queries;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID source;

	@BeforeEach
	void setUp() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		source = fixtures.account(fixtures.customer(), "PYG");
	}

	private Transfer pending(UUID customer, Instant createdAt) {
		return Transfer.pending(UUID.randomUUID(), customer, source, null, "4321",
				new Money(new BigDecimal("1000"), Currency.PYG), null, createdAt);
	}

	private Transfer completed(UUID customer, Instant createdAt, Instant completedAt) {
		Transfer transfer = pending(customer, createdAt).complete(completedAt);
		transfers.insert(transfer);
		return transfer;
	}

	private Transfer rejected(UUID customer, Instant createdAt) {
		Transfer transfer = pending(customer, createdAt).reject(RejectionReason.INSUFFICIENT_FUNDS);
		transfers.insert(transfer);
		return transfer;
	}

	private Transfer reversed(UUID customer, Instant createdAt, Instant completedAt) {
		Transfer transfer = pending(customer, createdAt).complete(completedAt)
			.reverse(completedAt.plusSeconds(60), "operador1", "x", BIG_WINDOW);
		transfers.insert(transfer);
		return transfer;
	}

	private static List<UUID> ids(Paged<Transfer> page) {
		return page.items().stream().map(Transfer::id).toList();
	}

	// ---- the customer's list

	@Test
	void theCustomerListIsNewestFirstWithTheIdBreakingTies() {
		UUID customer = UUID.randomUUID();
		Instant t = Instant.parse("2026-11-18T10:00:00Z");
		Transfer oldest = rejected(customer, t);
		rejected(customer, t.plusSeconds(60));
		rejected(customer, t.plusSeconds(60));
		Transfer newest = completed(customer, t.plusSeconds(120), t.plusSeconds(121));

		Paged<Transfer> page = queries.findByCustomer(customer, new PageRequest(0, 10));

		// SQL Server orders uniqueidentifier differently from Java's UUID, so the tie is checked against the database.
		List<UUID> tieInDatabaseOrder = jdbc.queryForList(
				"SELECT id FROM transfers.tbq_transfers WHERE customer_id = ? AND created_at = ? ORDER BY id DESC",
				UUID.class, customer.toString(), java.time.LocalDateTime.ofInstant(t.plusSeconds(60), java.time.ZoneOffset.UTC));
		assertThat(ids(page)).hasSize(4);
		assertThat(ids(page).get(0)).isEqualTo(newest.id());
		assertThat(ids(page).subList(1, 3)).containsExactlyElementsOf(tieInDatabaseOrder);
		assertThat(ids(page).get(3)).isEqualTo(oldest.id());
		assertThat(page.totalItems()).isEqualTo(4);
		assertThat(page.totalPages()).isEqualTo(1);
	}

	@Test
	void theCustomerListIsPaginatedAndOnlyShowsTheirOwnTransfers() {
		UUID customer = UUID.randomUUID();
		UUID other = UUID.randomUUID();
		Instant t = Instant.parse("2026-11-18T10:00:00Z");
		List<Transfer> mine = List.of(rejected(customer, t), rejected(customer, t.plusSeconds(1)),
				rejected(customer, t.plusSeconds(2)), rejected(customer, t.plusSeconds(3)), rejected(customer, t.plusSeconds(4)));
		rejected(other, t.plusSeconds(10));

		Paged<Transfer> first = queries.findByCustomer(customer, new PageRequest(0, 2));
		Paged<Transfer> second = queries.findByCustomer(customer, new PageRequest(1, 2));
		Paged<Transfer> last = queries.findByCustomer(customer, new PageRequest(2, 2));
		Paged<Transfer> beyond = queries.findByCustomer(customer, new PageRequest(3, 2));

		assertThat(ids(first)).containsExactly(mine.get(4).id(), mine.get(3).id());
		assertThat(ids(second)).containsExactly(mine.get(2).id(), mine.get(1).id());
		assertThat(ids(last)).containsExactly(mine.get(0).id());
		assertThat(beyond.items()).isEmpty();
		assertThat(first.totalItems()).isEqualTo(5);
		assertThat(first.totalPages()).isEqualTo(3);
		assertThat(first.page()).isZero();
		assertThat(first.size()).isEqualTo(2);
		assertThat(queries.findByCustomer(UUID.randomUUID(), new PageRequest(0, 20)).items()).isEmpty();
	}

	// ---- the operator's window

	@Test
	void theRecentListHasTheWindowEdgesInclusiveAndOrdersByCompletionOrCreation() {
		UUID customer = UUID.randomUUID();
		Transfer atTheEdge = completed(customer, SINCE.minusSeconds(5), SINCE);
		completed(customer, SINCE.minusSeconds(5), SINCE.minusMillis(1));
		Transfer reversed = reversed(customer, SINCE.minusSeconds(5), SINCE.plus(Duration.ofHours(1)));
		Transfer completedLater = completed(customer, SINCE.minus(Duration.ofHours(30)), SINCE.plus(Duration.ofHours(3)));
		Transfer rejectedInside = rejected(customer, SINCE.plus(Duration.ofHours(2)));
		rejected(customer, SINCE.minusMillis(1));
		Transfer rejectedNewest = rejected(customer, SINCE.plus(Duration.ofHours(4)));
		pendingRow(customer, SINCE.plus(Duration.ofHours(5)));

		Paged<Transfer> page = queries.findRecent(SINCE, new PageRequest(0, 20));

		// by coalesce(completed_at, created_at) descending: a rejected one is ordered by its creation date
		assertThat(ids(page)).containsExactly(rejectedNewest.id(), completedLater.id(), rejectedInside.id(),
				reversed.id(), atTheEdge.id());
		assertThat(page.totalItems()).isEqualTo(5);
	}

	@Test
	void theRecentListIsPaginated() {
		UUID customer = UUID.randomUUID();
		List<Transfer> inside = List.of(completed(customer, SINCE, SINCE.plusSeconds(1)),
				rejected(customer, SINCE.plusSeconds(2)), completed(customer, SINCE, SINCE.plusSeconds(3)),
				rejected(customer, SINCE.plusSeconds(4)), completed(customer, SINCE, SINCE.plusSeconds(5)));

		Paged<Transfer> first = queries.findRecent(SINCE, new PageRequest(0, 2));
		Paged<Transfer> second = queries.findRecent(SINCE, new PageRequest(1, 2));
		Paged<Transfer> last = queries.findRecent(SINCE, new PageRequest(2, 2));

		assertThat(ids(first)).containsExactly(inside.get(4).id(), inside.get(3).id());
		assertThat(ids(second)).containsExactly(inside.get(2).id(), inside.get(1).id());
		assertThat(ids(last)).containsExactly(inside.get(0).id());
		assertThat(first.totalItems()).isEqualTo(5);
		assertThat(first.totalPages()).isEqualTo(3);
	}

	@Test
	void theRecentListShowsTheTransfersOfEveryCustomer() {
		Transfer one = completed(UUID.randomUUID(), SINCE, SINCE.plusSeconds(1));
		Transfer two = completed(UUID.randomUUID(), SINCE, SINCE.plusSeconds(2));

		assertThat(ids(queries.findRecent(SINCE, new PageRequest(0, 20)))).containsExactly(two.id(), one.id());
	}

	private void pendingRow(UUID customer, Instant createdAt) {
		transfers.insert(pending(customer, createdAt));
	}

}

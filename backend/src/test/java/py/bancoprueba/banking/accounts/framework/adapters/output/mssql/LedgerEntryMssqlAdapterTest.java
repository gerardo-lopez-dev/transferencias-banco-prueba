package py.bancoprueba.banking.accounts.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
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
import py.bancoprueba.banking.accounts.application.ports.output.LedgerEntryOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.EntryPage;
import py.bancoprueba.banking.accounts.domain.vo.EntryType;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.support.LedgerFixtures;

/**
 * The SQL Server adapter against a real database. The ledger is append-only, so each test creates its own
 * account inside a transaction that rolls back: nothing is deleted and nothing leaks to other tests.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class LedgerEntryMssqlAdapterTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID CARLOS_PYG = UUID.fromString("cccccccc-0000-0000-0000-000000000003");

	private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 10, 12, 0, 0);

	@Autowired
	private LedgerEntryOutputPort port;

	@Autowired
	private JdbcTemplate jdbc;

	private LedgerFixtures fixtures;

	private UUID account;

	@BeforeEach
	void setUp() {
		fixtures = new LedgerFixtures(jdbc);
		account = fixtures.account(ANA, "PYG");
	}

	private static Instant utc(LocalDateTime time) {
		return time.toInstant(java.time.ZoneOffset.UTC);
	}

	private EntryPage page(int page, int size) {
		return port.findPage(account, Currency.PYG, null, null, new PageRequest(page, size));
	}

	@Test
	void ordersByDateDescending() {
		UUID oldest = fixtures.entry(account, "CREDIT", "100", "100", "old", null, T0);
		UUID newest = fixtures.entry(account, "CREDIT", "50", "150", "new", null, T0.plusDays(2));
		UUID middle = fixtures.entry(account, "DEBIT", "20", "130", "mid", null, T0.plusDays(1));

		assertThat(page(0, 20).items()).extracting(LedgerEntry::id).containsExactly(newest, middle, oldest);
	}

	@Test
	void sameInstantIsBrokenByIdDescendingSoTheOrderIsStable() {
		UUID low = fixtures.entry(UUID.fromString("00000000-0000-0000-0000-000000000001"), account, "CREDIT", "1", "1",
				"a", null, T0);
		UUID high = fixtures.entry(UUID.fromString("ffffffff-0000-0000-0000-000000000001"), account, "CREDIT", "1", "2",
				"b", null, T0);
		UUID mid = fixtures.entry(UUID.fromString("88888888-0000-0000-0000-000000000001"), account, "CREDIT", "1", "3",
				"c", null, T0);

		List<UUID> first = page(0, 20).items().stream().map(LedgerEntry::id).toList();
		List<UUID> second = page(0, 20).items().stream().map(LedgerEntry::id).toList();

		assertThat(first).containsExactly(high, mid, low).isEqualTo(second);
	}

	@Test
	void pagesDoNotOverlapAndTheTotalIsReported() {
		for (int i = 0; i < 25; i++) {
			fixtures.entry(account, "CREDIT", "10", String.valueOf(10 * (i + 1)), "entry " + i, null, T0.plusMinutes(i));
		}

		EntryPage first = page(0, 10);
		EntryPage second = page(1, 10);
		EntryPage third = page(2, 10);
		EntryPage beyond = page(3, 10);

		assertThat(first.items()).hasSize(10);
		assertThat(second.items()).hasSize(10);
		assertThat(third.items()).hasSize(5);
		assertThat(beyond.items()).isEmpty();
		assertThat(first.totalItems()).isEqualTo(25);
		assertThat(beyond.totalItems()).isEqualTo(25);
		assertThat(first.totalPages()).isEqualTo(3);
		List<UUID> all = new java.util.ArrayList<>();
		for (EntryPage p : List.of(first, second, third)) {
			p.items().forEach(e -> all.add(e.id()));
		}
		assertThat(all).doesNotHaveDuplicates().hasSize(25);
		// Newest first across the pages.
		assertThat(first.items().get(0).description()).isEqualTo("entry 24");
		assertThat(third.items().get(4).description()).isEqualTo("entry 0");
	}

	@Test
	void fromIsInclusiveAndToIsExclusive() {
		UUID before = fixtures.entry(account, "CREDIT", "1", "1", "before", null, T0.minusSeconds(1));
		UUID atFrom = fixtures.entry(account, "CREDIT", "1", "2", "at from", null, T0);
		UUID inside = fixtures.entry(account, "CREDIT", "1", "3", "inside", null, T0.plusHours(5));
		UUID atTo = fixtures.entry(account, "CREDIT", "1", "4", "at to", null, T0.plusDays(1));

		EntryPage result = port.findPage(account, Currency.PYG, utc(T0), utc(T0.plusDays(1)), new PageRequest(0, 20));

		assertThat(result.items()).extracting(LedgerEntry::id).containsExactly(inside, atFrom);
		assertThat(result.totalItems()).isEqualTo(2);
		assertThat(List.of(before, atTo)).doesNotContainAnyElementsOf(result.items().stream().map(LedgerEntry::id).toList());
	}

	@Test
	void oneSidedBoundsFilterOnlyThatSide() {
		fixtures.entry(account, "CREDIT", "1", "1", "early", null, T0);
		fixtures.entry(account, "CREDIT", "1", "2", "late", null, T0.plusDays(3));

		assertThat(port.findPage(account, Currency.PYG, utc(T0.plusDays(1)), null, new PageRequest(0, 20)).items())
			.extracting(LedgerEntry::description).containsExactly("late");
		assertThat(port.findPage(account, Currency.PYG, null, utc(T0.plusDays(1)), new PageRequest(0, 20)).items())
			.extracting(LedgerEntry::description).containsExactly("early");
	}

	@Test
	void onlyTheEntriesOfThatAccountComeBack() {
		UUID other = fixtures.account(ANA, "PYG");
		fixtures.entry(other, "CREDIT", "1", "1", "other account", null, T0);
		fixtures.entry(account, "CREDIT", "1", "1", "mine", null, T0);

		assertThat(page(0, 20).items()).extracting(LedgerEntry::description).containsExactly("mine");
	}

	@Test
	void counterpartyNumberIsResolvedAndAmountsHaveTheCurrencyScale() {
		fixtures.entry(account, "DEBIT", "350000", "1650000", "Transferencia a ****4321", CARLOS_PYG, T0);
		fixtures.entry(account, "CREDIT", "2000000", "2000000", "Depósito en ventanilla", null, T0.minusDays(1));

		List<LedgerEntry> items = page(0, 20).items();

		assertThat(items.get(0).type()).isEqualTo(EntryType.DEBIT);
		assertThat(items.get(0).counterpartyNumber().masked()).isEqualTo("****4321");
		assertThat(items.get(0).amount().amount().toPlainString()).isEqualTo("350000");
		assertThat(items.get(0).occurredAt()).isEqualTo(utc(T0));
		assertThat(items.get(1).counterpartyNumber()).isNull();
	}

	@Test
	void usdAmountsComeBackWithTwoDecimals() {
		UUID usd = fixtures.account(ANA, "USD");
		fixtures.entry(usd, "CREDIT", "120.5", "120.5", "Depósito", null, T0);

		LedgerEntry entry = port.findPage(usd, Currency.USD, null, null, new PageRequest(0, 20)).items().get(0);

		assertThat(entry.amount().amount().toPlainString()).isEqualTo("120.50");
		assertThat(entry.balanceAfter().amount().toPlainString()).isEqualTo("120.50");
	}

	@Test
	void seedAccountPagesWithoutOverlap() {
		UUID anaPyg = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
		EntryPage first = port.findPage(anaPyg, Currency.PYG, null, null, new PageRequest(0, 10));
		EntryPage second = port.findPage(anaPyg, Currency.PYG, null, null, new PageRequest(1, 10));

		assertThat(first.totalItems()).isGreaterThanOrEqualTo(25);
		assertThat(first.items()).hasSize(10);
		assertThat(second.items()).extracting(LedgerEntry::id)
			.doesNotContainAnyElementsOf(first.items().stream().map(LedgerEntry::id).toList());
		assertThat(first.items().get(0).occurredAt()).isAfter(first.items().get(9).occurredAt());
	}

}

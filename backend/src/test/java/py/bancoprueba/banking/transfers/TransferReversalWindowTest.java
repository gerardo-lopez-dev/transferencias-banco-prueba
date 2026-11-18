package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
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

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.MutableClock;
import py.bancoprueba.banking.support.MutableClockConfiguration;
import py.bancoprueba.banking.transfers.application.usecases.ListRecentTransfersUseCase;
import py.bancoprueba.banking.transfers.application.usecases.OperatorTransfer;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/**
 * The 24-hour window of the reversal, exactly, with a clock the test moves (D10). Exactly 24 hours after the completion
 * the reversal still works; one second later it is refused and nothing changes. Calls the use cases directly: the
 * tokens of an HTTP call are checked against the same clock.
 */
@Import({ TestcontainersConfiguration.class, MutableClockConfiguration.class })
@SpringBootTest
class TransferReversalWindowTest {

	private static final Duration WINDOW = Duration.ofHours(24);

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	@Autowired
	private ListRecentTransfersUseCase listRecent;

	@Autowired
	private MutableClock clock;

	@Autowired
	private Clock appClock;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	private UUID customer;

	private Account source;

	private Account destination;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(db.customer(), "PYG", "0");
	}

	private Transfer transfer(String amount) {
		return ((TransferResult.Completed) transferMoney.transfer(new TransferCommand(customer,
				new IdempotencyKey(UUID.randomUUID()), source.id(), destination.number(), amount, null))).transfer();
	}

	private boolean listed(Transfer transfer) {
		return listRecent.list(new PageRequest(0, 100)).items().stream()
			.map(OperatorTransfer::details)
			.anyMatch(details -> details.transfer().id().equals(transfer.id()));
	}

	@Test
	void theApplicationUsesTheControlledClock() {
		assertThat(appClock).isSameAs(clock);
	}

	@Test
	void exactlyTwentyFourHoursAfterCompletionTheReversalStillWorks() {
		Transfer transfer = transfer("1500000");
		clock.set(transfer.completedAt().plus(WINDOW));

		OperatorTransfer atTheEdge = listRecent.list(new PageRequest(0, 100)).items().stream()
			.filter(item -> item.details().transfer().id().equals(transfer.id()))
			.findFirst()
			.orElseThrow();
		assertThat(atTheEdge.reversible()).isTrue();

		Transfer reversed = reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null))
			.transfer();

		assertThat(reversed.status()).isEqualTo(TransferStatus.REVERSADA);
		assertThat(reversed.reversedAt()).isEqualTo(transfer.completedAt().plus(WINDOW));
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("0");
	}

	@Test
	void oneSecondAfterTheWindowTheReversalIsRefusedAndNothingChanges() {
		Transfer transfer = transfer("1500000");
		clock.set(transfer.completedAt().plus(WINDOW).plusSeconds(1));
		List<?> entriesBefore = db.entriesOfTransfer(transfer.id());

		assertThatThrownBy(() -> reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null)))
			.isInstanceOf(ReversalWindowExpiredException.class);

		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
		assertThat(db.balance(source)).isEqualByComparingTo("3500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("1500000");
		assertThat(db.entriesOfTransfer(transfer.id())).isEqualTo(entriesBefore).hasSize(2);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");
		assertThat(db.auditActions("transfer:" + transfer.id())).containsExactly("TRANSFER_COMPLETED", "REVERSAL_REJECTED");
		assertThat(jdbc.queryForObject(
				"SELECT result FROM audit.tbq_audit_log WHERE resource = ? AND action = 'REVERSAL_REJECTED'", String.class,
				"transfer:" + transfer.id())).isEqualTo("REVERSAL_WINDOW_EXPIRED");
	}

	@Test
	void theOperatorListEndsExactlyWhereTheWindowEnds() {
		Transfer transfer = transfer("1000");

		clock.set(transfer.completedAt().plus(WINDOW));
		assertThat(listed(transfer)).isTrue();

		clock.set(transfer.completedAt().plus(WINDOW).plusMillis(1));
		assertThat(listed(transfer)).isFalse();
	}

	@Test
	void aTransferCompletedYesterdayInParaguayReturnsTheLimitOfThatDayNotOfToday() {
		Transfer transfer = transfer("1500000");
		// The day of the limit is the day of the completion: move the whole story to the previous day, then reverse today.
		Instant yesterday = transfer.completedAt().minus(Duration.ofHours(30));
		jdbc.update("UPDATE transfers.tbq_transfers SET completed_at = ?, created_at = ? WHERE id = ?",
				java.time.LocalDateTime.ofInstant(yesterday, java.time.ZoneOffset.UTC),
				java.time.LocalDateTime.ofInstant(yesterday, java.time.ZoneOffset.UTC), transfer.id().toString());
		java.time.LocalDate completedDay = yesterday.atZone(java.time.ZoneId.of("America/Asuncion")).toLocalDate();
		java.time.LocalDate today = transfer.completedAt().atZone(java.time.ZoneId.of("America/Asuncion")).toLocalDate();
		jdbc.update("UPDATE transfers.tbq_daily_usage SET business_day = ? WHERE customer_id = ? AND currency = 'PYG'",
				completedDay, customer.toString());
		// Today has its own usage from another transfer of the customer: it must not be touched by the reversal.
		jdbc.update("INSERT INTO transfers.tbq_daily_usage (customer_id, currency, business_day, total) VALUES (?, 'PYG', ?, 700)",
				customer.toString(), today);
		clock.set(yesterday.plus(Duration.ofHours(10)));

		reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null));

		assertThat(jdbc.queryForObject(
				"SELECT total FROM transfers.tbq_daily_usage WHERE customer_id = ? AND currency = 'PYG' AND business_day = ?",
				java.math.BigDecimal.class, customer.toString(), completedDay)).isEqualByComparingTo("0");
		assertThat(jdbc.queryForObject(
				"SELECT total FROM transfers.tbq_daily_usage WHERE customer_id = ? AND currency = 'PYG' AND business_day = ?",
				java.math.BigDecimal.class, customer.toString(), today)).isEqualByComparingTo("700");
	}

}

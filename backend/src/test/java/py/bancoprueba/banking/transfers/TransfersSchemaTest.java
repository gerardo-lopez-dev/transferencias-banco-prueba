package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.support.LedgerFixtures;
import py.bancoprueba.banking.transfers.domain.vo.DailyLimit;

/** The transfers schema: its own history, its CHECK constraints and the idempotency primary key. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TransfersSchemaTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DailyLimit dailyLimit;

	@Test
	void transfersHasItsOwnSuccessfulHistoryInItsOwnSchema() {
		List<String> versions = jdbc.queryForList(
				"SELECT version FROM transfers.flyway_schema_history WHERE success = 1 AND version IS NOT NULL ORDER BY installed_rank",
				String.class);
		assertThat(versions).containsExactly("1", "2", "3", "4", "4.1", "5", "6");
		for (String table : List.of("tbq_transfers", "tbq_idempotency_keys", "tbq_daily_usage", "tbq_outbox")) {
			assertThat(tableCount("transfers", table)).as(table).isEqualTo(1);
			assertThat(tableCount("dbo", table)).as("dbo." + table).isZero();
		}
	}

	@Test
	void theDailyLimitComesFromTheConfigurationDefaults() {
		assertThat(dailyLimit.limitFor(Currency.PYG)).isEqualTo(new Money(new BigDecimal("20000000"), Currency.PYG));
		assertThat(dailyLimit.limitFor(Currency.USD).amount().toPlainString()).isEqualTo("3000.00");
	}

	@Test
	@Transactional
	void unknownStatusIsRejected() {
		UUID source = newAccount();
		assertThatThrownBy(() -> insertTransfer(source, "ANULADA", null, "100", "PYG"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_transfers_status");
	}

	@Test
	@Transactional
	void everyStateOfThePdfIsAccepted() {
		UUID source = newAccount();
		insertTransfer(source, "PENDIENTE", null, "100", "PYG");
		insertTransfer(source, "COMPLETADA", null, "100", "PYG");
		insertTransfer(source, "RECHAZADA", "INSUFFICIENT_FUNDS", "100", "PYG");
		insertTransfer(source, "REVERSADA", null, "100", "PYG", true);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_transfers WHERE source_account_id = ?",
				Integer.class, source.toString())).isEqualTo(4);
	}

	@Test
	@Transactional
	void aRejectedTransferWithoutReasonIsRejected() {
		UUID source = newAccount();
		assertThatThrownBy(() -> insertTransfer(source, "RECHAZADA", null, "100", "PYG"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_transfers_reason");
	}

	@Test
	@Transactional
	void aReasonOnATransferThatIsNotRejectedIsRejected() {
		UUID source = newAccount();
		assertThatThrownBy(() -> insertTransfer(source, "COMPLETADA", "INSUFFICIENT_FUNDS", "100", "PYG"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_transfers_reason");
	}

	// ---- RFC-006: the reversal columns and their CHECK

	@Test
	@Transactional
	void aReversedTransferWithoutDateOrOperatorIsRejected() {
		UUID source = newAccount();

		assertThatThrownBy(() -> insertTransfer(source, "REVERSADA", null, "100", "PYG", false))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_transfers_reversal");
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO transfers.tbq_transfers (id, customer_id, source_account_id, destination_last4, amount, currency, status, created_at, completed_at, reversed_at) VALUES (?, ?, ?, '4321', 100, 'PYG', 'REVERSADA', SYSUTCDATETIME(), SYSUTCDATETIME(), SYSUTCDATETIME())",
				UUID.randomUUID().toString(), ANA.toString(), source.toString()))
			.hasMessageContaining("ck_tbq_transfers_reversal");
	}

	@Test
	@Transactional
	void reversalDataOnATransferThatIsNotReversedIsRejected() {
		UUID source = newAccount();

		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO transfers.tbq_transfers (id, customer_id, source_account_id, destination_last4, amount, currency, status, created_at, completed_at, reversed_at, reversed_by) VALUES (?, ?, ?, '4321', 100, 'PYG', 'COMPLETADA', SYSUTCDATETIME(), SYSUTCDATETIME(), SYSUTCDATETIME(), 'operador1')",
				UUID.randomUUID().toString(), ANA.toString(), source.toString()))
			.hasMessageContaining("ck_tbq_transfers_reversal");
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO transfers.tbq_transfers (id, customer_id, source_account_id, destination_last4, amount, currency, status, created_at, completed_at, reversal_reason) VALUES (?, ?, ?, '4321', 100, 'PYG', 'COMPLETADA', SYSUTCDATETIME(), SYSUTCDATETIME(), 'motivo')",
				UUID.randomUUID().toString(), ANA.toString(), source.toString()))
			.hasMessageContaining("ck_tbq_transfers_reversal");
	}

	@Test
	@Transactional
	void aCompletedTransferCanBeReversedAndTheReasonIsOptional() {
		UUID source = newAccount();
		UUID id = insertTransfer(source, "COMPLETADA", null, "100", "PYG");

		int rows = jdbc.update(
				"UPDATE transfers.tbq_transfers SET status = 'REVERSADA', reversed_at = SYSUTCDATETIME(), reversed_by = 'operador1' WHERE id = ?",
				id.toString());

		assertThat(rows).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT reversal_reason FROM transfers.tbq_transfers WHERE id = ?", String.class,
				id.toString())).isNull();
	}

	@Test
	void theRowsOfRfc005StayValidAndTheReversalColumnsAreNull() {
		// The seed and the earlier tests of this class leave transfers behind: none of them has reversal data.
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM transfers.tbq_transfers WHERE status <> 'REVERSADA' AND (reversed_at IS NOT NULL OR reversed_by IS NOT NULL OR reversal_reason IS NOT NULL)",
				Integer.class)).isZero();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys.indexes WHERE name IN ('ix_tbq_transfers_completed_at', 'ix_tbq_transfers_customer_created')",
				Integer.class)).isEqualTo(2);
	}

	@Test
	@Transactional
	void amountMustBePositiveAndCurrencyKnown() {
		UUID source = newAccount();
		assertThatThrownBy(() -> insertTransfer(source, "PENDIENTE", null, "0", "PYG"))
			.hasMessageContaining("ck_tbq_transfers_amount");
		assertThatThrownBy(() -> insertTransfer(source, "PENDIENTE", null, "-5", "PYG"))
			.hasMessageContaining("ck_tbq_transfers_amount");
		assertThatThrownBy(() -> insertTransfer(source, "PENDIENTE", null, "5", "EUR"))
			.hasMessageContaining("ck_tbq_transfers_currency");
	}

	@Test
	@Transactional
	void theSourceAccountMustExist() {
		assertThatThrownBy(() -> insertTransfer(UUID.randomUUID(), "PENDIENTE", null, "100", "PYG"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_tbq_transfers_source");
	}

	@Test
	@Transactional
	void theIdempotencyKeyIsUniquePerCustomerAndKey() {
		UUID source = newAccount();
		UUID transfer = insertTransfer(source, "PENDIENTE", null, "100", "PYG");
		UUID customer = UUID.randomUUID();
		UUID key = UUID.randomUUID();
		insertKey(customer, key, transfer);

		assertThatThrownBy(() -> insertKey(customer, key, transfer)).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("pk_tbq_idempotency_keys");

		// Another customer may use the same UUID, and the same customer another one.
		insertKey(UUID.randomUUID(), key, transfer);
		insertKey(customer, UUID.randomUUID(), transfer);
	}

	@Test
	@Transactional
	void anIdempotencyKeyPointsToAnExistingTransfer() {
		assertThatThrownBy(() -> insertKey(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_tbq_idem_transfer");
	}

	@Test
	@Transactional
	void dailyUsageHasOneRowPerCustomerCurrencyAndDayAndNeverNegative() {
		UUID customer = UUID.randomUUID();
		LocalDate day = LocalDate.of(2026, 11, 18);
		insertUsage(customer, "PYG", day, "10");

		assertThatThrownBy(() -> insertUsage(customer, "PYG", day, "20")).hasMessageContaining("pk_tbq_daily_usage");
		insertUsage(customer, "USD", day, "20");
		insertUsage(customer, "PYG", day.plusDays(1), "20");
		assertThatThrownBy(() -> insertUsage(UUID.randomUUID(), "PYG", day, "-1"))
			.hasMessageContaining("ck_tbq_daily_usage_total");
	}

	private UUID newAccount() {
		return new LedgerFixtures(jdbc).account(ANA, "PYG");
	}

	private UUID insertTransfer(UUID source, String status, String reason, String amount, String currency) {
		return insertTransfer(source, status, reason, amount, currency, false);
	}

	/** {@code reversalData}: also fills the date and the operator, which a REVERSADA transfer must have. */
	private UUID insertTransfer(UUID source, String status, String reason, String amount, String currency,
			boolean reversalData) {
		UUID id = UUID.randomUUID();
		if (reversalData) {
			jdbc.update(
					"INSERT INTO transfers.tbq_transfers (id, customer_id, source_account_id, destination_last4, amount, currency, status, created_at, completed_at, reversed_at, reversed_by) VALUES (?, ?, ?, '4321', ?, ?, ?, SYSUTCDATETIME(), SYSUTCDATETIME(), SYSUTCDATETIME(), 'operador1')",
					id.toString(), ANA.toString(), source.toString(), new BigDecimal(amount), currency, status);
			return id;
		}
		jdbc.update(
				"INSERT INTO transfers.tbq_transfers (id, customer_id, source_account_id, destination_last4, amount, currency, status, rejection_reason, created_at) VALUES (?, ?, ?, '4321', ?, ?, ?, ?, SYSUTCDATETIME())",
				id.toString(), ANA.toString(), source.toString(), new BigDecimal(amount), currency, status, reason);
		return id;
	}

	private void insertKey(UUID customer, UUID key, UUID transfer) {
		jdbc.update(
				"INSERT INTO transfers.tbq_idempotency_keys (customer_id, idempotency_key, fingerprint, transfer_id, created_at) VALUES (?, ?, ?, ?, SYSUTCDATETIME())",
				customer.toString(), key.toString(), "a".repeat(64), transfer.toString());
	}

	private void insertUsage(UUID customer, String currency, LocalDate day, String total) {
		jdbc.update("INSERT INTO transfers.tbq_daily_usage (customer_id, currency, business_day, total) VALUES (?, ?, ?, ?)",
				customer.toString(), currency, day, new BigDecimal(total));
	}

	private int tableCount(String schema, String table) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
				Integer.class, schema, table);
	}

}

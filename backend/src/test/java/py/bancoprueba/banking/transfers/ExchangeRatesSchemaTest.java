package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.LedgerFixtures;

/** The exchange rates table (append-only, checked values) and the conversion columns of tbq_transfers (RFC-012). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ExchangeRatesSchemaTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final String SEED_RATE_ID = "dddddddd-0000-0000-0000-000000000001";

	private static final String SEED_RATE_SELECT = "SELECT * FROM transfers.tbq_exchange_rates WHERE id = '" + SEED_RATE_ID + "'";

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void theSeedRateIsTheFictitiousOneAndIsTheOnlyRow() {
		// Other tests insert rates inside a rolled-back transaction, so only the seed row is committed.
		Map<String, Object> rate = jdbc.queryForMap(SEED_RATE_SELECT);
		assertThat((BigDecimal) rate.get("buy_rate")).isEqualByComparingTo("7300");
		assertThat((BigDecimal) rate.get("sell_rate")).isEqualByComparingTo("7400");
		assertThat(rate.get("base_currency")).isEqualTo("USD");
		assertThat(rate.get("quote_currency")).isEqualTo("PYG");
		assertThat(((Timestamp) rate.get("valid_from")).toLocalDateTime())
			.isEqualTo(LocalDateTime.parse("2026-01-01T03:00:00"));
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_exchange_rates", Integer.class)).isEqualTo(1);
	}

	@Test
	@Transactional
	void aNewRateIsANewRowAndTheOldOneStays() {
		insertRate("7350", "7450", "2026-11-21 03:00:00");

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_exchange_rates", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForList(SEED_RATE_SELECT)).hasSize(1);
	}

	@Test
	@Transactional
	void anUnusedRateCanBeCorrected() {
		String id = insertRate("7350", "7450", "2026-11-21 03:00:00");

		jdbc.update("UPDATE transfers.tbq_exchange_rates SET sell_rate = 7460 WHERE id = ?", id);

		assertThat(jdbc.queryForObject("SELECT sell_rate FROM transfers.tbq_exchange_rates WHERE id = ?", BigDecimal.class, id))
			.isEqualByComparingTo("7460");
	}

	@Test
	@Transactional
	void anUnusedRateCanBeDeleted() {
		String id = insertRate("7350", "7450", "2026-11-21 03:00:00");

		jdbc.update("DELETE FROM transfers.tbq_exchange_rates WHERE id = ?", id);

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_exchange_rates WHERE id = ?", Integer.class, id))
			.isZero();
	}

	@Test
	@Transactional
	void correctingAnUnusedRateLeavingSellBelowBuyIsRejected() {
		String id = insertRate("7350", "7450", "2026-11-21 03:00:00");

		assertThatThrownBy(() -> jdbc.update("UPDATE transfers.tbq_exchange_rates SET sell_rate = 7000 WHERE id = ?", id))
			.hasMessageContaining("ck_tbq_exchange_rates_values");
	}

	/**
	 * Not @Transactional on purpose: the trigger's THROW rolls back the whole transaction, so the rate, the transfer
	 * and the check that the row did not change must live outside the rejected one. The rows are removed at the end.
	 */
	@Test
	void updateOfAUsedRateIsRejectedAndTheRateDoesNotChange() {
		String id = insertRate("7350", "7450", "2099-01-01 03:00:00");
		UUID source = newAccount();
		String transferId = insertTransferReturningId(source, id);
		try {
			Map<String, Object> before = jdbc.queryForMap("SELECT * FROM transfers.tbq_exchange_rates WHERE id = ?", id);

			assertThatThrownBy(() -> jdbc.update("UPDATE transfers.tbq_exchange_rates SET sell_rate = 9999 WHERE id = ?", id))
				.hasMessageContaining("an exchange rate used by a transfer cannot be changed");

			assertThat(jdbc.queryForMap("SELECT * FROM transfers.tbq_exchange_rates WHERE id = ?", id)).isEqualTo(before);
		}
		finally {
			jdbc.update("DELETE FROM transfers.tbq_transfers WHERE id = ?", transferId);
			jdbc.update("DELETE FROM accounts.tbq_accounts WHERE id = ?", source.toString());
			jdbc.update("DELETE FROM transfers.tbq_exchange_rates WHERE id = ?", id);
		}
	}

	/** The foreign key from tbq_transfers already blocks a DELETE or an id change of a used rate, before the trigger runs. */
	@Test
	@Transactional
	void deleteOfAUsedRateIsRejected() {
		String id = insertRate("7350", "7450", "2026-11-21 03:00:00");
		insertTransfer(newAccount(), "COMPLETADA", "PYG", ConversionColumns.FULL, id);

		assertThatThrownBy(() -> jdbc.update("DELETE FROM transfers.tbq_exchange_rates WHERE id = ?", id))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_tbq_transfers_rate");
	}

	@Test
	@Transactional
	void changingTheIdOfAUsedRateIsRejected() {
		String id = insertRate("7350", "7450", "2026-11-21 03:00:00");
		insertTransfer(newAccount(), "COMPLETADA", "PYG", ConversionColumns.FULL, id);

		assertThatThrownBy(() -> jdbc.update("UPDATE transfers.tbq_exchange_rates SET id = ? WHERE id = ?",
				UUID.randomUUID().toString(), id))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@Transactional
	void aSellRateBelowTheBuyRateIsRejected() {
		assertThatThrownBy(() -> insertRate("7400", "7300", "2026-11-21 03:00:00"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_exchange_rates_values");
	}

	@Test
	@Transactional
	void aBuyRateOfZeroOrLessIsRejected() {
		assertThatThrownBy(() -> insertRate("0", "7300", "2026-11-21 03:00:00"))
			.hasMessageContaining("ck_tbq_exchange_rates_values");
		assertThatThrownBy(() -> insertRate("-1", "7300", "2026-11-21 03:00:00"))
			.hasMessageContaining("ck_tbq_exchange_rates_values");
	}

	@Test
	@Transactional
	void equalBuyAndSellRatesAreAccepted() {
		insertRate("7300", "7300", "2026-11-21 03:00:00");
	}

	@Test
	@Transactional
	void onlyTheUsdPygPairIsAccepted() {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO transfers.tbq_exchange_rates (id, base_currency, quote_currency, buy_rate, sell_rate, valid_from, created_at) VALUES (?, 'EUR', 'PYG', 7300, 7400, '2026-11-21 03:00:00', SYSUTCDATETIME())",
				UUID.randomUUID().toString())).hasMessageContaining("ck_tbq_exchange_rates_pair");
	}

	@Test
	@Transactional
	void twoRatesWithTheSameValidFromAreRejected() {
		insertRate("7350", "7450", "2026-11-21 03:00:00");

		assertThatThrownBy(() -> insertRate("7360", "7460", "2026-11-21 03:00:00"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("uq_tbq_exchange_rates_from");
	}

	// ---- the conversion columns of tbq_transfers

	@Test
	@Transactional
	void aTransferWithoutConversionStaysValid() {
		UUID source = newAccount();

		insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.NONE);
		insertTransfer(source, "RECHAZADA", "PYG", ConversionColumns.NONE);

		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM transfers.tbq_transfers WHERE source_account_id = ? AND credited_amount IS NULL",
				Integer.class, source.toString())).isEqualTo(2);
	}

	@Test
	@Transactional
	void theTransfersOfEarlierRfcsHaveNoConversion() {
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM transfers.tbq_transfers WHERE exchange_rate_id IS NOT NULL OR exchange_rate IS NOT NULL OR rate_side IS NOT NULL OR credited_amount IS NOT NULL OR credited_currency IS NOT NULL",
				Integer.class)).isZero();
	}

	@Test
	@Transactional
	void aCompletedAndAReversedTransferCanCarryAFullConversion() {
		UUID source = newAccount();

		insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.FULL);
		insertTransfer(source, "REVERSADA", "PYG", ConversionColumns.FULL);

		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT exchange_rate, rate_side, credited_amount, credited_currency FROM transfers.tbq_transfers WHERE source_account_id = ? AND credited_amount IS NOT NULL",
				source.toString());
		assertThat(rows).hasSize(2);
		assertThat((BigDecimal) rows.get(0).get("credited_amount")).isEqualByComparingTo("202.70");
		assertThat(rows.get(0)).containsEntry("rate_side", "SELL").containsEntry("credited_currency", "USD");
	}

	@Test
	@Transactional
	void aHalfFilledConversionIsRejected() {
		UUID source = newAccount();

		assertThatThrownBy(() -> insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.ONLY_CREDITED_AMOUNT))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_transfers_conversion");
		assertThatThrownBy(() -> insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.MISSING_SIDE))
			.hasMessageContaining("ck_tbq_transfers_conversion");
	}

	@Test
	@Transactional
	void aConversionToTheSameCurrencyIsRejected() {
		UUID source = newAccount();

		assertThatThrownBy(() -> insertTransfer(source, "COMPLETADA", "USD", ConversionColumns.FULL))
			.hasMessageContaining("ck_tbq_transfers_conversion");
	}

	@Test
	@Transactional
	void aCreditedAmountOfZeroIsRejected() {
		UUID source = newAccount();

		assertThatThrownBy(() -> insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.ZERO_CREDITED))
			.hasMessageContaining("ck_tbq_transfers_conversion");
	}

	@Test
	@Transactional
	void aConversionOnAnyOtherStateIsRejected() {
		UUID source = newAccount();

		assertThatThrownBy(() -> insertTransfer(source, "PENDIENTE", "PYG", ConversionColumns.FULL))
			.hasMessageContaining("ck_tbq_transfers_conversion");
		assertThatThrownBy(() -> insertTransfer(source, "RECHAZADA", "PYG", ConversionColumns.FULL))
			.hasMessageContaining("ck_tbq_transfers_conversion");
	}

	@Test
	@Transactional
	void aConversionPointsToAnExistingRate() {
		UUID source = newAccount();

		assertThatThrownBy(() -> insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.UNKNOWN_RATE))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_tbq_transfers_rate");
	}

	private enum ConversionColumns {
		NONE, FULL, ONLY_CREDITED_AMOUNT, MISSING_SIDE, ZERO_CREDITED, UNKNOWN_RATE
	}

	private String insertRate(String buy, String sell, String validFrom) {
		String id = UUID.randomUUID().toString();
		jdbc.update(
				"INSERT INTO transfers.tbq_exchange_rates (id, base_currency, quote_currency, buy_rate, sell_rate, valid_from, created_at) VALUES (?, 'USD', 'PYG', ?, ?, ?, SYSUTCDATETIME())",
				id, new BigDecimal(buy), new BigDecimal(sell), Timestamp.valueOf(validFrom));
		return id;
	}

	private String insertTransferReturningId(UUID source, String rateId) {
		insertTransfer(source, "COMPLETADA", "PYG", ConversionColumns.FULL, rateId);
		return jdbc.queryForObject("SELECT id FROM transfers.tbq_transfers WHERE source_account_id = ?", String.class,
				source.toString());
	}

	private UUID newAccount() {
		return new LedgerFixtures(jdbc).account(ANA, "PYG");
	}

	/** Inserts a transfer of 1.500.000 {@code currency}; the conversion columns vary with {@code columns} (all use the seed rate). */
	private void insertTransfer(UUID source, String status, String currency, ConversionColumns columns) {
		insertTransfer(source, status, currency, columns, SEED_RATE_ID);
	}

	/** Same as above, but the conversion points to {@code rateIdValue}. */
	private void insertTransfer(UUID source, String status, String currency, ConversionColumns columns, String rateIdValue) {
		String reason = "RECHAZADA".equals(status) ? "INSUFFICIENT_FUNDS" : null;
		String completedAt = "COMPLETADA".equals(status) || "REVERSADA".equals(status) ? "SYSUTCDATETIME()" : "NULL";
		String reversedAt = "REVERSADA".equals(status) ? "SYSUTCDATETIME()" : "NULL";
		String reversedBy = "REVERSADA".equals(status) ? "'operador1'" : "NULL";
		String rateId = columns == ConversionColumns.UNKNOWN_RATE ? "'" + UUID.randomUUID() + "'" : "'" + rateIdValue + "'";
		String conversion = switch (columns) {
			case NONE -> "NULL, NULL, NULL, NULL, NULL";
			case FULL, UNKNOWN_RATE -> rateId + ", 7400, 'SELL', 202.70, 'USD'";
			case ONLY_CREDITED_AMOUNT -> "NULL, NULL, NULL, 202.70, NULL";
			case MISSING_SIDE -> rateId + ", 7400, NULL, 202.70, 'USD'";
			case ZERO_CREDITED -> rateId + ", 7400, 'SELL', 0, 'USD'";
		};
		jdbc.update("INSERT INTO transfers.tbq_transfers (id, customer_id, source_account_id, destination_last4, amount, currency, status, rejection_reason, created_at, completed_at, reversed_at, reversed_by, exchange_rate_id, exchange_rate, rate_side, credited_amount, credited_currency) VALUES (?, ?, ?, '8765', 1500000, ?, ?, ?, SYSUTCDATETIME(), "
				+ completedAt + ", " + reversedAt + ", " + reversedBy + ", " + conversion + ")",
				UUID.randomUUID().toString(), ANA.toString(), source.toString(), currency, status, reason);
	}

}

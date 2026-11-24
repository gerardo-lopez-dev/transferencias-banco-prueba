package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.MutableClock;
import py.bancoprueba.banking.support.MutableClockConfiguration;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.ReversalInsufficientFundsException;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/**
 * Transfers between currencies, end to end against a real SQL Server (RFC-012, tasks 5.1 and 5.2). The seed rate
 * (buy 7.300, sell 7.400, from 2026-01-01) is the one in force; a test that needs another one commits it with a
 * {@code valid_from} after the transfer and moves the controlled clock past it, and the rate is deleted at the end
 * (no transfer uses it), so the seed stays the only committed row.
 */
@Import({ TestcontainersConfiguration.class, MutableClockConfiguration.class })
@SpringBootTest
class TransferCrossCurrencyTest {

	private static final String SEED_RATE_ID = "dddddddd-0000-0000-0000-000000000001";

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JdbcTemplate jdbc;

	private final List<String> insertedRates = new ArrayList<>();

	private CommittedAccounts db;

	private UUID customer;

	private UUID otherCustomer;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		otherCustomer = db.customer();
	}

	@AfterEach
	void removeInsertedRates() {
		insertedRates.forEach(id -> jdbc.update("DELETE FROM transfers.tbq_exchange_rates WHERE id = ?", id));
	}

	private TransferResult transfer(Account source, Account destination, String amount, IdempotencyKey key) {
		return transferMoney.transfer(new TransferCommand(customer, key, source.id(), destination.number(), amount, null));
	}

	private Transfer completed(Account source, Account destination, String amount) {
		return ((TransferResult.Completed) transfer(source, destination, amount, new IdempotencyKey(UUID.randomUUID())))
			.transfer();
	}

	/** Commits a rate that starts one hour from now, and returns the instant two hours from now (when it is in force). */
	private Instant insertRateInAnHour(String buy, String sell) {
		String id = UUID.randomUUID().toString();
		Instant from = clock.instant().plus(Duration.ofHours(1));
		jdbc.update(
				"INSERT INTO transfers.tbq_exchange_rates (id, base_currency, quote_currency, buy_rate, sell_rate, valid_from, created_at) VALUES (?, 'USD', 'PYG', ?, ?, ?, SYSUTCDATETIME())",
				id, new BigDecimal(buy), new BigDecimal(sell),
				Timestamp.valueOf(LocalDateTime.ofInstant(from, ZoneOffset.UTC)));
		insertedRates.add(id);
		return clock.instant().plus(Duration.ofHours(2));
	}

	// ---- 5.1

	@Test
	void pygToUsdDebitsPesosCreditsDollarsAndStoresTheConversion() {
		Account source = db.account(customer, "PYG", "2000000");
		Account destination = db.account(otherCustomer, "USD", "0.00");

		Transfer transfer = completed(source, destination, "1500000");

		assertThat(db.balance(source)).isEqualByComparingTo("500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("202.70");
		List<Map<String, Object>> entries = db.entriesOfTransfer(transfer.id());
		assertThat(entries).hasSize(2);
		assertThat((BigDecimal) entries.get(0).get("amount")).isEqualByComparingTo("1500000");
		assertThat((BigDecimal) entries.get(0).get("balance_after")).isEqualByComparingTo("500000");
		assertThat((BigDecimal) entries.get(1).get("amount")).isEqualByComparingTo("202.70");
		assertThat((BigDecimal) entries.get(1).get("balance_after")).isEqualByComparingTo("202.70");
		Map<String, Object> row = db.transferRow(transfer.id());
		assertThat(row.get("exchange_rate_id").toString()).isEqualToIgnoringCase(SEED_RATE_ID);
		assertThat((BigDecimal) row.get("exchange_rate")).isEqualByComparingTo("7400");
		assertThat(row.get("rate_side")).isEqualTo("SELL");
		assertThat((BigDecimal) row.get("credited_amount")).isEqualByComparingTo("202.70");
		assertThat(row.get("credited_currency")).isEqualTo("USD");
		// the limit is counted in the currency of the source
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");
		assertThat(db.dailyUsage(customer, "USD")).isEqualByComparingTo("0");
	}

	@Test
	void usdToPygOnTheCustomersOwnAccountsCreditsPesosAtTheBuyRate() {
		Account source = db.account(customer, "USD", "150.00");
		Account destination = db.account(customer, "PYG", "0");

		Transfer transfer = completed(source, destination, "100.00");

		assertThat(db.balance(source)).isEqualByComparingTo("50.00");
		assertThat(db.balance(destination)).isEqualByComparingTo("730000");
		Map<String, Object> row = db.transferRow(transfer.id());
		assertThat((BigDecimal) row.get("exchange_rate")).isEqualByComparingTo("7300");
		assertThat(row.get("rate_side")).isEqualTo("BUY");
		assertThat((BigDecimal) row.get("credited_amount")).isEqualByComparingTo("730000");
		assertThat(row.get("credited_currency")).isEqualTo("PYG");
		assertThat(db.dailyUsage(customer, "USD")).isEqualByComparingTo("100.00");
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
	}

	@Test
	void withoutARateInForceTheTransferIsRejectedAndNothingChanges() {
		// before the seed rate starts (2026-01-01T03:00Z) there is no rate
		clock.set(Instant.parse("2025-12-31T12:00:00Z"));
		Account source = db.account(customer, "PYG", "2000000");
		Account destination = db.account(otherCustomer, "USD", "10.00");

		TransferResult result = transfer(source, destination, "1500000", new IdempotencyKey(UUID.randomUUID()));

		Transfer rejected = ((TransferResult.Rejected) result).transfer();
		assertThat(rejected.rejectionReason()).isEqualTo(RejectionReason.EXCHANGE_RATE_UNAVAILABLE);
		assertThat(db.balance(source)).isEqualByComparingTo("2000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("10.00");
		assertThat(db.entries(source)).isZero();
		assertThat(db.entries(destination)).isZero();
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.transfers(customer, "RECHAZADA", "EXCHANGE_RATE_UNAVAILABLE")).isEqualTo(1);
		assertThat(db.transferRow(rejected.id()).get("credited_amount")).isNull();
		assertThat(db.auditEvents("transfer:" + rejected.id())).isEqualTo(1);
	}

	@Test
	void sameCurrencyStillWorksWithoutARate() {
		clock.set(Instant.parse("2025-12-31T12:00:00Z"));
		Account source = db.account(customer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "PYG", "0");

		Transfer transfer = completed(source, destination, "400");

		assertThat(db.balance(destination)).isEqualByComparingTo("400");
		assertThat(db.transferRow(transfer.id()).get("exchange_rate")).isNull();
	}

	@Test
	void onePesoToDollarsIsTooSmallAndNothingChanges() {
		Account source = db.account(customer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "USD", "0.00");

		TransferResult result = transfer(source, destination, "1", new IdempotencyKey(UUID.randomUUID()));

		assertThat(((TransferResult.Rejected) result).transfer().rejectionReason())
			.isEqualTo(RejectionReason.AMOUNT_TOO_SMALL);
		assertThat(db.balance(source)).isEqualByComparingTo("1000");
		assertThat(db.balance(destination)).isEqualByComparingTo("0.00");
		assertThat(db.entries(source)).isZero();
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
	}

	@Test
	void repeatingTheKeyAfterARateChangeReturnsTheSameAnswerWithTheOriginalRate() {
		Account source = db.account(customer, "PYG", "2000000");
		Account destination = db.account(otherCustomer, "USD", "0.00");
		IdempotencyKey key = new IdempotencyKey(UUID.randomUUID());
		Transfer first = ((TransferResult.Completed) transfer(source, destination, "1500000", key)).transfer();

		clock.set(insertRateInAnHour("7400", "7500"));
		Transfer second = ((TransferResult.Completed) transfer(source, destination, "1500000", key)).transfer();

		assertThat(second).isEqualTo(first);
		assertThat(second.credited().amount()).isEqualByComparingTo("202.70");
		assertThat(second.conversion().rate()).isEqualByComparingTo("7400");
		assertThat(db.balance(source)).isEqualByComparingTo("500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("202.70");
		assertThat(db.transfers(customer)).isEqualTo(1);
	}

	// ---- 5.2

	@Test
	void reversalReturnsWhatWasDebitedAndCreditedWithoutReadingTheNewRate() {
		Account source = db.account(customer, "PYG", "2000000");
		Account destination = db.account(otherCustomer, "USD", "0.00");
		Transfer transfer = completed(source, destination, "1500000");
		clock.set(insertRateInAnHour("7400", "7500"));

		Transfer reversed = reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null))
			.transfer();

		// 1.500.000 / 7.500 would be 200,00: the reversal returns the stored 202,70, not a new quote
		assertThat(reversed.status()).isEqualTo(TransferStatus.REVERSADA);
		assertThat(reversed.conversion()).isEqualTo(transfer.conversion());
		assertThat(db.balance(source)).isEqualByComparingTo("2000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("0.00");
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.dailyUsage(customer, "USD")).isEqualByComparingTo("0");
		List<Map<String, Object>> entries = db.entriesOfTransfer(transfer.id());
		assertThat(entries).hasSize(4);
		BigDecimal debitedUsd = BigDecimal.ZERO;
		BigDecimal creditedPyg = BigDecimal.ZERO;
		for (Map<String, Object> entry : entries) {
			if (entry.get("account_id").toString().equalsIgnoreCase(destination.id().toString())
					&& "DEBIT".equals(entry.get("type").toString())) {
				debitedUsd = (BigDecimal) entry.get("amount");
			}
			if (entry.get("account_id").toString().equalsIgnoreCase(source.id().toString())
					&& "CREDIT".equals(entry.get("type").toString())) {
				creditedPyg = creditedPyg.add((BigDecimal) entry.get("amount"));
			}
		}
		assertThat(debitedUsd).isEqualByComparingTo("202.70");
		assertThat(creditedPyg).isEqualByComparingTo("1500000");
	}

	@Test
	void reversalIsRefusedWhenTheDestinationNoLongerHasTheDollars() {
		Account source = db.account(customer, "PYG", "2000000");
		Account destination = db.account(otherCustomer, "USD", "0.00");
		Transfer transfer = completed(source, destination, "1500000");
		// the destination customer spent the dollars (a direct update: the test only needs the balance)
		jdbc.update("UPDATE accounts.tbq_accounts SET balance = 100.00 WHERE id = ?", destination.id().toString());

		assertThatThrownBy(() -> reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null)))
			.isInstanceOf(ReversalInsufficientFundsException.class);

		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
		assertThat(db.balance(source)).isEqualByComparingTo("500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("100.00");
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");
		assertThat(db.entriesOfTransfer(transfer.id())).hasSize(2);
	}

}

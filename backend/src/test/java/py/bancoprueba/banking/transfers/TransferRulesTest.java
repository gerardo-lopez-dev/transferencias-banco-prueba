package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * The rules of the transfer against a real SQL Server, with committed data (no test transaction): the "insufficient
 * funds" test of the statement, the destination and source validations, the daily limit and "everything in one
 * transaction". Each test has its own customer, so nothing depends on the seed or on the other tests.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TransferRulesTest {

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	private UUID customer;

	private UUID otherCustomer;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		otherCustomer = db.customer();
	}

	private TransferResult transfer(UUID who, Account source, String destinationNumber, String amount) {
		return transferMoney.transfer(new TransferCommand(who, new IdempotencyKey(UUID.randomUUID()), source.id(),
				destinationNumber, amount, null));
	}

	private static RejectionReason reasonOf(TransferResult result) {
		return ((TransferResult.Rejected) result).transfer().rejectionReason();
	}

	// ---- PDF: insufficient funds

	@Test
	void insufficientFundsIsRecordedAsRejectedAndNothingMoves() {
		Account source = db.account(customer, "PYG", "1000000");
		Account destination = db.account(otherCustomer, "PYG", "500");

		TransferResult result = transfer(customer, source, destination.number(), "1000001");

		assertThat(reasonOf(result)).isEqualTo(RejectionReason.INSUFFICIENT_FUNDS);
		UUID transferId = ((TransferResult.Rejected) result).transfer().id();
		assertThat(db.balance(source)).isEqualByComparingTo("1000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("500");
		assertThat(db.entries(source)).isZero();
		assertThat(db.entries(destination)).isZero();
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.transfers(customer, "RECHAZADA", "INSUFFICIENT_FUNDS")).isEqualTo(1);
		assertThat(db.transfers(customer, "COMPLETADA")).isZero();
		assertThat(db.auditEvents("transfer:" + transferId)).isEqualTo(1);
	}

	@Test
	void theWholeBalanceCanBeTransferred() {
		Account source = db.account(customer, "PYG", "1000000");
		Account destination = db.account(otherCustomer, "PYG", "0");

		assertThat(transfer(customer, source, destination.number(), "1000000")).isInstanceOf(TransferResult.Completed.class);

		assertThat(db.balance(source)).isEqualByComparingTo("0");
		assertThat(db.balance(destination)).isEqualByComparingTo("1000000");
		assertThat(db.entries(source)).isEqualTo(1);
		assertThat(db.entries(destination)).isEqualTo(1);
	}

	// ---- destination and source validations: rejected, recorded, nothing moves

	@Test
	void unknownDestinationIsRejected() {
		Account source = db.account(customer, "PYG", "1000");

		TransferResult result = transfer(customer, source, "9999999999", "100");

		assertThat(reasonOf(result)).isEqualTo(RejectionReason.DESTINATION_NOT_FOUND);
		assertNothingMoved(source);
		assertThat(db.transfers(customer, "RECHAZADA", "DESTINATION_NOT_FOUND")).isEqualTo(1);
	}

	@Test
	void inactiveDestinationIsRejected() {
		Account source = db.account(customer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "PYG", "0", "INACTIVE");

		assertThat(reasonOf(transfer(customer, source, destination.number(), "100")))
			.isEqualTo(RejectionReason.DESTINATION_INACTIVE);
		assertNothingMoved(source);
		assertThat(db.entries(destination)).isZero();
	}

	@Test
	void sameAccountIsRejected() {
		Account source = db.account(customer, "PYG", "1000");

		assertThat(reasonOf(transfer(customer, source, source.number(), "100"))).isEqualTo(RejectionReason.SAME_ACCOUNT);
		assertNothingMoved(source);
	}

	@Test
	void otherCurrencyDestinationIsRejected() {
		Account source = db.account(customer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "USD", "10.00");

		assertThat(reasonOf(transfer(customer, source, destination.number(), "100")))
			.isEqualTo(RejectionReason.CURRENCY_MISMATCH);
		assertNothingMoved(source);
		assertThat(db.balance(destination)).isEqualByComparingTo("10.00");
	}

	@Test
	void inactiveSourceIsRejected() {
		Account source = db.account(customer, "PYG", "1000", "INACTIVE");
		Account destination = db.account(otherCustomer, "PYG", "0");

		assertThat(reasonOf(transfer(customer, source, destination.number(), "100")))
			.isEqualTo(RejectionReason.SOURCE_INACTIVE);
		assertNothingMoved(source);
	}

	@Test
	void anotherCustomersSourceIsNotFoundAndNothingIsRecorded() {
		Account foreign = db.account(otherCustomer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "PYG", "0");

		assertThatThrownBy(() -> transfer(customer, foreign, destination.number(), "100"))
			.isInstanceOf(py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException.class);

		assertThat(db.transfers(customer)).isZero();
		assertThat(db.idempotencyKeys(customer)).isZero();
		assertThat(db.balance(foreign)).isEqualByComparingTo("1000");
	}

	@Test
	void badAmountsRecordNothing() {
		Account source = db.account(customer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "PYG", "0");

		for (String amount : new String[] { "0", "100.50", "-5", "abc" }) {
			assertThatThrownBy(() -> transfer(customer, source, destination.number(), amount))
				.isInstanceOf(py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException.class);
		}

		assertThat(db.transfers(customer)).isZero();
		assertThat(db.idempotencyKeys(customer)).isZero();
	}

	// ---- daily limit

	@Test
	void exactlyTheLimitPassesAndOneMoreIsRejected() {
		Account source = db.account(customer, "PYG", "100000000");
		Account destination = db.account(otherCustomer, "PYG", "0");

		assertThat(transfer(customer, source, destination.number(), "15000000")).isInstanceOf(TransferResult.Completed.class);
		assertThat(transfer(customer, source, destination.number(), "5000000")).isInstanceOf(TransferResult.Completed.class);
		TransferResult over = transfer(customer, source, destination.number(), "1");

		assertThat(reasonOf(over)).isEqualTo(RejectionReason.DAILY_LIMIT_EXCEEDED);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("20000000");
		assertThat(db.completedTotal(customer, "PYG")).isEqualByComparingTo("20000000");
		assertThat(db.balance(source)).isEqualByComparingTo("80000000");
	}

	@Test
	void oneMoreThanTheLimitInASingleTransferIsRejected() {
		Account source = db.account(customer, "PYG", "100000000");
		Account destination = db.account(otherCustomer, "PYG", "0");
		transfer(customer, source, destination.number(), "15000000");

		TransferResult result = transfer(customer, source, destination.number(), "5000001");

		assertThat(reasonOf(result)).isEqualTo(RejectionReason.DAILY_LIMIT_EXCEEDED);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("15000000");
		assertThat(db.balance(source)).isEqualByComparingTo("85000000");
		assertThat(db.entries(source)).isEqualTo(1);
	}

	@Test
	void theLimitIsPerCustomerAndPerCurrency() {
		Account pygSource = db.account(customer, "PYG", "50000000");
		Account pygDestination = db.account(otherCustomer, "PYG", "0");
		Account usdSource = db.account(customer, "USD", "5000.00");
		Account usdDestination = db.account(otherCustomer, "USD", "0.00");
		transfer(customer, pygSource, pygDestination.number(), "20000000");

		// Dollars have their own limit (3000.00), whatever happened in guaranies.
		assertThat(transfer(customer, usdSource, usdDestination.number(), "3000.00")).isInstanceOf(TransferResult.Completed.class);
		assertThat(reasonOf(transfer(customer, usdSource, usdDestination.number(), "0.01")))
			.isEqualTo(RejectionReason.DAILY_LIMIT_EXCEEDED);
		// Another customer has their own total.
		Account theirSource = db.account(otherCustomer, "PYG", "50000000");
		Account theirDestination = db.account(customer, "PYG", "0");
		assertThat(transfer(otherCustomer, theirSource, theirDestination.number(), "20000000"))
			.isInstanceOf(TransferResult.Completed.class);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("20000000");
		assertThat(db.dailyUsage(customer, "USD")).isEqualByComparingTo("3000.00");
	}

	@Test
	void rejectedTransfersDoNotAddToTheLimit() {
		Account source = db.account(customer, "PYG", "1000");
		Account destination = db.account(otherCustomer, "PYG", "0");

		transfer(customer, source, destination.number(), "5000");
		transfer(customer, source, "9999999999", "10");

		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.transfers(customer, "RECHAZADA")).isEqualTo(2);
	}

	// ---- everything in one transaction

	@Test
	void aFailureAfterTheDebitUndoesEverything() {
		Account source = db.account(customer, "PYG", "1000000");
		// The largest balance DECIMAL(19,4) holds: crediting one more peso fails in the database, AFTER the source
		// was debited (the posting updates the source first). The whole transaction must go away.
		Account destination = db.account(otherCustomer, "PYG", "999999999999999");

		assertThatThrownBy(() -> transfer(customer, source, destination.number(), "1"))
			.isInstanceOf(RuntimeException.class);

		assertThat(db.balance(source)).isEqualByComparingTo("1000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("999999999999999");
		assertThat(db.entries(source)).isZero();
		assertThat(db.entries(destination)).isZero();
		assertThat(db.transfers(customer)).isZero();
		assertThat(db.idempotencyKeys(customer)).isZero();
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
	}

	private void assertNothingMoved(Account source) {
		assertThat(db.balance(source)).isGreaterThan(java.math.BigDecimal.ZERO);
		assertThat(db.entries(source)).isZero();
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.transfers(customer, "COMPLETADA")).isZero();
		assertThat(db.transfers(customer, "RECHAZADA")).isEqualTo(1);
	}

}

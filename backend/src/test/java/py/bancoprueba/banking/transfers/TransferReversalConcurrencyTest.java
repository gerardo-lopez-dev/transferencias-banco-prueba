package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.Parallel;
import py.bancoprueba.banking.support.TestTokens;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.ReversalInsufficientFundsException;
import py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * Concurrency of the reversal (D4, D10) against a real SQL Server, with committed data. Real parallel transactions need
 * committed rows, so every test makes its own customers and accounts. A deadlock fails the test (timeout), it does not
 * hang the build.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Timeout(180)
class TransferReversalConcurrencyTest {

	private static final Duration LIMIT = Duration.ofSeconds(60);

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
	}

	private Transfer transfer(UUID customer, Account from, Account to, String amount) {
		return ((TransferResult.Completed) transferMoney.transfer(new TransferCommand(customer,
				new IdempotencyKey(UUID.randomUUID()), from.id(), to.number(), amount, null))).transfer();
	}

	/** The outcome of a reversal as a short word, so a test can count the outcomes. */
	private String reverse(UUID transferId, String operator) {
		try {
			reverseTransfer.reverse(new ReverseTransferCommand(transferId, operator, null));
			return "REVERSED";
		}
		catch (TransferAlreadyReversedException e) {
			return "ALREADY_REVERSED";
		}
		catch (ReversalInsufficientFundsException e) {
			return "NO_FUNDS";
		}
	}

	// ---- two operators, the same transfer

	@Test
	void twoSimultaneousReversalsOfTheSameTransferReturnTheMoneyOnce() {
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "5000000");
		Account destination = db.account(db.customer(), "PYG", "100000");
		Transfer transfer = transfer(customer, source, destination, "1500000");

		List<String> outcomes = Parallel.together(2, i -> () -> reverse(transfer.id(), "operador" + i), LIMIT);

		assertThat(outcomes).containsExactlyInAnyOrder("REVERSED", "ALREADY_REVERSED");
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("100000");
		// 2 originals + exactly 2 counter-entries (not 4)
		assertThat(db.entriesOfTransfer(transfer.id())).hasSize(4);
		assertThat(db.entries(source)).isEqualTo(2);
		assertThat(db.entries(destination)).isEqualTo(2);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("REVERSADA");
		assertThat(db.auditActions("transfer:" + transfer.id()))
			.containsExactlyInAnyOrder("TRANSFER_COMPLETED", "TRANSFER_REVERSED", "REVERSAL_REJECTED");
	}

	@Test
	void twoSimultaneousHttpReversalsAnswer200And409() {
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "5000000");
		Account destination = db.account(db.customer(), "PYG", "100000");
		Transfer transfer = transfer(customer, source, destination, "1500000");
		String token = TestTokens.operator(encoder);

		List<Integer> statuses = Parallel.together(2, i -> () -> mvc
			.perform(post("/api/v1/operations/transfers/" + transfer.id() + "/reversal").header(HttpHeaders.AUTHORIZATION, token))
			.andReturn()
			.getResponse()
			.getStatus(), LIMIT);

		assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.entriesOfTransfer(transfer.id())).hasSize(4);
	}

	@Test
	void tenSimultaneousReversalsOfTheSameTransferStillReturnTheMoneyOnce() {
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "5000000");
		Account destination = db.account(db.customer(), "PYG", "100000");
		Transfer transfer = transfer(customer, source, destination, "1500000");

		List<String> outcomes = Parallel.together(10, i -> () -> reverse(transfer.id(), "operador" + i), LIMIT);

		assertThat(outcomes.stream().filter("REVERSED"::equals).count()).isEqualTo(1);
		assertThat(outcomes.stream().filter("ALREADY_REVERSED"::equals).count()).isEqualTo(9);
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.entriesOfTransfer(transfer.id())).hasSize(4);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
	}

	// ---- a reversal against a new transfer out of the destination account

	@Test
	void aReversalAndANewTransferOutOfTheDestinationNeverMakeABalanceNegative() {
		for (int round = 0; round < 8; round++) {
			UUID customer = db.customer();
			UUID destinationOwner = db.customer();
			Account source = db.account(customer, "PYG", "5000000");
			Account destination = db.account(destinationOwner, "PYG", "100000");
			Account third = db.account(db.customer(), "PYG", "0");
			Transfer transfer = transfer(customer, source, destination, "1500000");
			// The destination holds 1.600.000: it cannot both give back 1.500.000 and spend 500.000.

			List<String> outcomes = Parallel.together(2, i -> () -> i == 0 ? reverse(transfer.id(), "operador1")
					: spend(destinationOwner, destination, third, "500000"), LIMIT);

			boolean reversed = outcomes.get(0).equals("REVERSED");
			boolean spent = outcomes.get(1).equals("COMPLETED");
			// Exactly one of the two wins, and the other one gets its expected refusal.
			assertThat(reversed ^ spent).as("round %d: %s", round, outcomes).isTrue();
			assertThat(outcomes.get(0)).isIn("REVERSED", "NO_FUNDS");
			assertThat(outcomes.get(1)).isIn("COMPLETED", RejectionReason.INSUFFICIENT_FUNDS.name());
			if (reversed) {
				assertThat(db.balance(destination)).isEqualByComparingTo("100000");
				assertThat(db.balance(source)).isEqualByComparingTo("5000000");
				assertThat(db.balance(third)).isEqualByComparingTo("0");
			}
			else {
				assertThat(db.balance(destination)).isEqualByComparingTo("1100000");
				assertThat(db.balance(source)).isEqualByComparingTo("3500000");
				assertThat(db.balance(third)).isEqualByComparingTo("500000");
				assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
			}
			assertNoNegativeBalance(source, destination, third);
		}
	}

	@Test
	void whenThereIsMoneyForBothTheReversalAndTheNewTransferAlwaysSucceedTogether() {
		for (int round = 0; round < 8; round++) {
			UUID customer = db.customer();
			UUID destinationOwner = db.customer();
			Account source = db.account(customer, "PYG", "5000000");
			Account destination = db.account(destinationOwner, "PYG", "100000");
			Account third = db.account(db.customer(), "PYG", "0");
			Transfer transfer = transfer(customer, source, destination, "1500000");

			// 1.600.000 - 1.500.000 (back) - 100.000 (spent) = 0: both fit, in any order, and nothing waits forever.
			List<String> outcomes = Parallel.together(2, i -> () -> i == 0 ? reverse(transfer.id(), "operador1")
					: spend(destinationOwner, destination, third, "100000"), LIMIT);

			assertThat(outcomes).as("round %d", round).containsExactly("REVERSED", "COMPLETED");
			assertThat(db.balance(destination)).isEqualByComparingTo("0");
			assertThat(db.balance(source)).isEqualByComparingTo("5000000");
			assertThat(db.balance(third)).isEqualByComparingTo("100000");
			assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
			assertThat(db.dailyUsage(destinationOwner, "PYG")).isEqualByComparingTo("100000");
		}
	}

	@Test
	void aReversalAndANewTransferOfTheOriginalCustomerShareTheDailyUsageWithoutDeadlock() {
		for (int round = 0; round < 8; round++) {
			UUID customer = db.customer();
			Account source = db.account(customer, "PYG", "9000000");
			Account destination = db.account(db.customer(), "PYG", "0");
			Account other = db.account(db.customer(), "PYG", "0");
			Transfer transfer = transfer(customer, source, destination, "1500000");

			// The same customer reverses (daily usage first, then both accounts) and transfers again to the SAME
			// destination account: they meet on the daily usage row and on both account rows, in the same order.
			List<String> outcomes = Parallel.together(2, i -> () -> i == 0 ? reverse(transfer.id(), "operador1")
					: spend(customer, source, destination, "700000"), LIMIT);

			assertThat(outcomes.get(0)).as("round %d", round).isIn("REVERSED", "NO_FUNDS");
			assertThat(outcomes.get(1)).isEqualTo("COMPLETED");
			assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo(
					outcomes.get(0).equals("REVERSED") ? "700000" : "2200000");
			assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo(db.completedTotal(customer, "PYG"));
			assertNoNegativeBalance(source, destination, other);
		}
	}

	private String spend(UUID customer, Account from, Account to, String amount) {
		TransferResult result = transferMoney.transfer(new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()),
				from.id(), to.number(), amount, null));
		return switch (result) {
			case TransferResult.Completed c -> "COMPLETED";
			case TransferResult.Rejected r -> r.transfer().rejectionReason().name();
			case TransferResult.KeyReused k -> "KEY_REUSED";
		};
	}

	private void assertNoNegativeBalance(Account... accounts) {
		for (Account account : accounts) {
			assertThat(db.balance(account)).isGreaterThanOrEqualTo(BigDecimal.ZERO);
		}
	}

}

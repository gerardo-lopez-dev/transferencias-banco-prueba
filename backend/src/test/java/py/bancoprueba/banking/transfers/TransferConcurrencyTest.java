package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.Parallel;
import py.bancoprueba.banking.support.TestTokens;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * The concurrency test of the statement and RA6, against a real SQL Server. Real parallel transactions need
 * committed data, so every test creates its own customers and accounts and only asserts on them. Each test has a
 * timeout: a deadlock fails the test, it does not hang the build.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Timeout(180)
class TransferConcurrencyTest {

	private static final Duration LIMIT = Duration.ofSeconds(150);

	@Autowired
	private TransferMoneyUseCase transferMoney;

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

	private TransferResult transfer(UUID customer, Account from, Account to, String amount) {
		return transferMoney.transfer(new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()), from.id(),
				to.number(), amount, null));
	}

	private static long completed(List<TransferResult> results) {
		return results.stream().filter(TransferResult.Completed.class::isInstance).count();
	}

	private static long rejectedFor(List<TransferResult> results, RejectionReason reason) {
		return results.stream()
			.filter(TransferResult.Rejected.class::isInstance)
			.map(r -> ((TransferResult.Rejected) r).transfer().rejectionReason())
			.filter(reason::equals)
			.count();
	}

	// ---- PDF: two at the same time that together exceed the balance

	@Test
	void twoSimultaneousTransfersThatExceedTheBalanceOnlyOneCompletes() {
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "1000000");
		Account destination = db.account(db.customer(), "PYG", "0");

		List<TransferResult> results = Parallel.together(2, i -> () -> transfer(customer, source, destination, "700000"),
				LIMIT);

		assertThat(completed(results)).isEqualTo(1);
		assertThat(rejectedFor(results, RejectionReason.INSUFFICIENT_FUNDS)).isEqualTo(1);
		assertThat(db.balance(source)).isEqualByComparingTo("300000");
		assertThat(db.balance(destination)).isEqualByComparingTo("700000");
		assertThat(db.entries(source)).isEqualTo(1);
		assertThat(db.transfers(customer, "COMPLETADA")).isEqualTo(1);
		assertThat(db.transfers(customer, "RECHAZADA", "INSUFFICIENT_FUNDS")).isEqualTo(1);
	}

	@Test
	void twoSimultaneousHttpRequestsThroughTheRealFilterChainOnlyOneCompletes() {
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "1000000");
		Account destination = db.account(db.customer(), "PYG", "0");
		String token = TestTokens.customer(encoder, customer, "cliente-test");
		String body = "{\"sourceAccountId\":\"" + source.id() + "\",\"destinationAccountNumber\":\""
				+ destination.number() + "\",\"amount\":\"700000\"}";

		List<Integer> statuses = Parallel.together(2, i -> () -> mvc.perform(post("/api/v1/transfers")
			.contentType(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.AUTHORIZATION, token)
			.header("Idempotency-Key", UUID.randomUUID().toString())
			.content(body)).andReturn().getResponse().getStatus(), LIMIT);

		assertThat(statuses).containsExactlyInAnyOrder(201, 422);
		assertThat(db.balance(source)).isEqualByComparingTo("300000");
		assertThat(db.balance(destination)).isEqualByComparingTo("700000");
	}

	// ---- RA6: fifty at the same time

	@Test
	void ra6FiftySimultaneousTransfersWithBalanceForThirty() {
		UUID customer = db.customer();
		UUID other = db.customer();
		Account source = db.account(customer, "PYG", "3000000");
		Account destination = db.account(other, "PYG", "0");
		long started = System.nanoTime();

		List<TransferResult> results = Parallel.together(50, i -> () -> transfer(customer, source, destination, "100000"),
				LIMIT);

		long millis = Duration.ofNanos(System.nanoTime() - started).toMillis();
		assertThat(completed(results)).isEqualTo(30);
		assertThat(rejectedFor(results, RejectionReason.INSUFFICIENT_FUNDS)).isEqualTo(20);
		// Balances: exactly initial - 30 x amount, destination + 30 x amount, nobody negative.
		assertThat(db.balance(source)).isEqualByComparingTo("0");
		assertThat(db.balance(destination)).isEqualByComparingTo("3000000");
		// 60 new entries: 30 debits and 30 credits.
		assertThat(db.entries(source)).isEqualTo(30);
		assertThat(db.entries(destination)).isEqualTo(30);
		// The chain of balance_after is exact: every step of 100000 appears once, so no entry was lost or duplicated,
		// and the sum of the entries equals the change of the balance.
		Set<BigDecimal> debitSteps = new HashSet<>(jdbc.queryForList(
				"SELECT balance_after FROM accounts.tbq_ledger_entries WHERE account_id = ? AND type = 'DEBIT'",
				BigDecimal.class, source.id().toString()));
		Set<BigDecimal> expectedDebitSteps = new HashSet<>();
		for (int k = 1; k <= 30; k++) {
			expectedDebitSteps.add(new BigDecimal(3000000 - k * 100000));
		}
		assertThat(debitSteps).usingElementComparator(BigDecimal::compareTo).containsExactlyInAnyOrderElementsOf(expectedDebitSteps);
		Set<BigDecimal> creditSteps = new HashSet<>(jdbc.queryForList(
				"SELECT balance_after FROM accounts.tbq_ledger_entries WHERE account_id = ? AND type = 'CREDIT'",
				BigDecimal.class, destination.id().toString()));
		Set<BigDecimal> expectedCreditSteps = new HashSet<>();
		for (int k = 1; k <= 30; k++) {
			expectedCreditSteps.add(new BigDecimal(k * 100000));
		}
		assertThat(creditSteps).usingElementComparator(BigDecimal::compareTo).containsExactlyInAnyOrderElementsOf(expectedCreditSteps);
		BigDecimal sourceEntriesNet = jdbc.queryForObject(
				"SELECT COALESCE(SUM(CASE type WHEN 'CREDIT' THEN amount ELSE -amount END), 0) FROM accounts.tbq_ledger_entries WHERE account_id = ?",
				BigDecimal.class, source.id().toString());
		assertThat(new BigDecimal("3000000").add(sourceEntriesNet)).isEqualByComparingTo(db.balance(source));
		assertThat(jdbc.queryForObject("SELECT MIN(balance_after) FROM accounts.tbq_ledger_entries WHERE account_id IN (?, ?)",
				BigDecimal.class, source.id().toString(), destination.id().toString())).isGreaterThanOrEqualTo(BigDecimal.ZERO);
		// One transfer row and one key per request, none duplicated; the limit counted only the completed ones.
		assertThat(db.transfers(customer)).isEqualTo(50);
		assertThat(db.transfers(customer, "COMPLETADA")).isEqualTo(30);
		assertThat(db.transfers(customer, "RECHAZADA", "INSUFFICIENT_FUNDS")).isEqualTo(20);
		assertThat(db.idempotencyKeys(customer)).isEqualTo(50);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("3000000");
		assertThat(db.completedTotal(customer, "PYG")).isEqualByComparingTo("3000000");

		System.out.printf(
				"RA6 | 50 simultaneous transfers of 100000 PYG | initial balance 3000000 | COMPLETADA %d | RECHAZADA %d (INSUFFICIENT_FUNDS) | final source %s | destination %s | entries %d | %d ms%n",
				completed(results), rejectedFor(results, RejectionReason.INSUFFICIENT_FUNDS), db.balance(source).toPlainString(),
				db.balance(destination).toPlainString(), db.entries(source) + db.entries(destination), millis);
	}

	// ---- the daily limit under concurrency

	@Test
	void theDailyLimitHoldsWhenTwoAccountsOfTheSameCustomerTransferAtOnce() {
		UUID customer = db.customer();
		Account first = db.account(customer, "PYG", "30000000");
		Account second = db.account(customer, "PYG", "30000000");
		Account destination = db.account(db.customer(), "PYG", "0");
		List<Account> sources = List.of(first, second);

		List<TransferResult> results = Parallel.together(2,
				i -> () -> transfer(customer, sources.get(i), destination, "15000000"), LIMIT);

		assertThat(completed(results)).isEqualTo(1);
		assertThat(rejectedFor(results, RejectionReason.DAILY_LIMIT_EXCEEDED)).isEqualTo(1);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("15000000");
		assertThat(db.completedTotal(customer, "PYG")).isEqualByComparingTo("15000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("15000000");
	}

	@Test
	void manyAccountsOfTheSameCustomerNeverGoOverTheLimitTogether() {
		UUID customer = db.customer();
		List<Account> sources = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			sources.add(db.account(customer, "PYG", "10000000"));
		}
		Account destination = db.account(db.customer(), "PYG", "0");

		// Six transfers of 7,000,000: only two fit in 20,000,000.
		List<TransferResult> results = Parallel.together(6,
				i -> () -> transfer(customer, sources.get(i), destination, "7000000"), LIMIT);

		assertThat(completed(results)).isEqualTo(2);
		assertThat(rejectedFor(results, RejectionReason.DAILY_LIMIT_EXCEEDED)).isEqualTo(4);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("14000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("14000000");
	}

	// ---- no deadlock

	@Test
	void crossTransfersBetweenTwoCustomersAllFinishWithoutDeadlock() {
		UUID x = db.customer();
		UUID y = db.customer();
		Account a = db.account(x, "PYG", "10000000");
		Account b = db.account(y, "PYG", "10000000");

		// 20 from A to B and 20 from B to A, all at the same time.
		List<TransferResult> results = Parallel.together(40,
				i -> () -> i % 2 == 0 ? transfer(x, a, b, "1000") : transfer(y, b, a, "1000"), LIMIT);

		assertThat(completed(results)).isEqualTo(40);
		assertThat(db.balance(a)).isEqualByComparingTo("10000000");
		assertThat(db.balance(b)).isEqualByComparingTo("10000000");
		assertThat(db.entries(a)).isEqualTo(40);
		assertThat(db.entries(b)).isEqualTo(40);
		assertThat(db.dailyUsage(x, "PYG")).isEqualByComparingTo("20000");
		assertThat(db.dailyUsage(y, "PYG")).isEqualByComparingTo("20000");
	}

	@Test
	void crossTransfersBetweenTwoAccountsOfTheSameCustomerAllFinishWithoutDeadlock() {
		UUID customer = db.customer();
		Account a = db.account(customer, "PYG", "5000000");
		Account b = db.account(customer, "PYG", "5000000");

		List<TransferResult> results = Parallel.together(40,
				i -> () -> i % 2 == 0 ? transfer(customer, a, b, "2500") : transfer(customer, b, a, "1000"), LIMIT);

		assertThat(completed(results)).isEqualTo(40);
		// 20 x 2500 out of A and 20 x 1000 into A.
		assertThat(db.balance(a)).isEqualByComparingTo(new BigDecimal(5000000 - 20 * 2500 + 20 * 1000));
		assertThat(db.balance(b)).isEqualByComparingTo(new BigDecimal(5000000 + 20 * 2500 - 20 * 1000));
		assertThat(db.balance(a).add(db.balance(b))).isEqualByComparingTo("10000000");
	}

	@Test
	void twentyDifferentCustomersTransferToTheSameAccountAtOnce() {
		Account destination = db.account(db.customer(), "PYG", "0");
		List<UUID> customers = new ArrayList<>();
		List<Account> sources = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			UUID customer = db.customer();
			customers.add(customer);
			sources.add(db.account(customer, "PYG", "100000"));
		}

		List<TransferResult> results = Parallel.together(20,
				i -> () -> transfer(customers.get(i), sources.get(i), destination, "40000"), LIMIT);

		assertThat(completed(results)).isEqualTo(20);
		assertThat(db.balance(destination)).isEqualByComparingTo(new BigDecimal(20 * 40000));
		assertThat(db.entries(destination)).isEqualTo(20);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_transfers WHERE destination_account_id = ?",
				Integer.class, destination.id().toString())).isEqualTo(20);
	}

}

package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
 * The idempotency test of the statement, against a real SQL Server with committed data: the same request twice is
 * one debit, a rejection repeats as the same rejection, the same key with another body is refused, two customers
 * may use the same key, and ten threads with the same key give ten identical answers and one debit.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Timeout(120)
class TransferIdempotencyTest {

	private static final Duration LIMIT = Duration.ofSeconds(90);

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	private UUID customer;

	private UUID otherCustomer;

	private Account source;

	private Account destination;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		otherCustomer = db.customer();
		source = db.account(customer, "PYG", "10000000");
		destination = db.account(otherCustomer, "PYG", "0");
	}

	private TransferCommand command(UUID who, UUID key, Account from, String amount) {
		return new TransferCommand(who, new IdempotencyKey(key), from.id(), destination.number(), amount, "Alquiler");
	}

	@Test
	void sameRequestTwiceIsOneDebitTwoEntriesAndTheSameAnswer() {
		TransferCommand command = command(customer, UUID.randomUUID(), source, "1500000");

		TransferResult first = transferMoney.transfer(command);
		TransferResult second = transferMoney.transfer(command);

		assertThat(first).isInstanceOf(TransferResult.Completed.class);
		assertThat(second).isEqualTo(first);
		assertThat(db.balance(source)).isEqualByComparingTo("8500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("1500000");
		assertThat(db.entries(source)).isEqualTo(1);
		assertThat(db.entries(destination)).isEqualTo(1);
		assertThat(db.transfers(customer)).isEqualTo(1);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");
		String resource = "transfer:" + ((TransferResult.Completed) first).transfer().id();
		assertThat(db.auditEvents(resource)).isEqualTo(1);
	}

	@Test
	void aRejectionIsRepeatedAsTheSameRejectionWithTheSameTransferId() {
		TransferCommand command = command(customer, UUID.randomUUID(), source, "10000001");

		TransferResult first = transferMoney.transfer(command);
		TransferResult second = transferMoney.transfer(command);

		assertThat(first).isInstanceOf(TransferResult.Rejected.class);
		assertThat(((TransferResult.Rejected) first).transfer().rejectionReason())
			.isEqualTo(RejectionReason.INSUFFICIENT_FUNDS);
		assertThat(second).isEqualTo(first);
		assertThat(db.transfers(customer)).isEqualTo(1);
		assertThat(db.auditEvents("transfer:" + ((TransferResult.Rejected) first).transfer().id())).isEqualTo(1);
		assertThat(db.balance(source)).isEqualByComparingTo("10000000");
	}

	@Test
	void sameKeyWithAnotherAmountIsReusedAndMovesNothingMore() {
		UUID key = UUID.randomUUID();
		transferMoney.transfer(command(customer, key, source, "1000"));

		TransferResult second = transferMoney.transfer(command(customer, key, source, "2000"));

		assertThat(second).isInstanceOf(TransferResult.KeyReused.class);
		assertThat(db.balance(source)).isEqualByComparingTo("9999000");
		assertThat(db.entries(source)).isEqualTo(1);
		assertThat(db.transfers(customer)).isEqualTo(1);
	}

	@Test
	void twoCustomersWithTheSameKeyAreTwoIndependentRequests() {
		UUID key = UUID.randomUUID();
		Account theirSource = db.account(otherCustomer, "PYG", "5000000");
		Account theirDestination = db.account(customer, "PYG", "0");

		TransferResult mine = transferMoney.transfer(command(customer, key, source, "1000"));
		TransferResult theirs = transferMoney.transfer(new TransferCommand(otherCustomer, new IdempotencyKey(key),
				theirSource.id(), theirDestination.number(), "2000", null));

		assertThat(mine).isInstanceOf(TransferResult.Completed.class);
		assertThat(theirs).isInstanceOf(TransferResult.Completed.class);
		assertThat(db.balance(source)).isEqualByComparingTo("9999000");
		assertThat(db.balance(theirSource)).isEqualByComparingTo("4998000");
	}

	@Test
	void tenThreadsWithTheSameKeyDebitOnceAndGetTenIdenticalAnswers() {
		TransferCommand command = command(customer, UUID.randomUUID(), source, "1500000");

		List<TransferResult> results = Parallel.together(10, i -> () -> transferMoney.transfer(command), LIMIT);

		assertThat(results).hasSize(10).allSatisfy(result -> assertThat(result).isInstanceOf(TransferResult.Completed.class));
		assertThat(results).containsOnly(results.get(0));
		assertThat(db.balance(source)).isEqualByComparingTo("8500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("1500000");
		assertThat(db.entries(source)).isEqualTo(1);
		assertThat(db.entries(destination)).isEqualTo(1);
		// The nine duplicates rolled back their own PENDIENTE transfer: only one row and one key remain.
		assertThat(db.transfers(customer)).isEqualTo(1);
		assertThat(db.idempotencyKeys(customer)).isEqualTo(1);
		assertThat(db.auditEvents("transfer:" + ((TransferResult.Completed) results.get(0)).transfer().id()))
			.isEqualTo(1);
	}

	@Test
	void tenHttpRequestsWithTheSameKeyDebitOnceAndGetTenIdenticalResponses() {
		String token = TestTokens.customer(encoder, customer, "cliente-test");
		String key = UUID.randomUUID().toString();
		String body = "{\"sourceAccountId\":\"" + source.id() + "\",\"destinationAccountNumber\":\""
				+ destination.number() + "\",\"amount\":\"1500000\"}";

		List<String> responses = Parallel.together(10, i -> () -> {
			var response = mvc.perform(post("/api/v1/transfers").contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, token)
				.header("Idempotency-Key", key)
				.content(body)).andReturn().getResponse();
			return response.getStatus() + " " + response.getContentAsString();
		}, LIMIT);

		assertThat(responses.get(0)).startsWith("201 ");
		assertThat(responses).containsOnly(responses.get(0));
		assertThat(db.balance(source)).isEqualByComparingTo("8500000");
		assertThat(db.entries(source)).isEqualTo(1);
		assertThat(db.transfers(customer)).isEqualTo(1);
	}

	@Test
	void tenThreadsWithTheSameKeyAndARejectionGiveTenIdenticalRejections() {
		TransferCommand command = command(customer, UUID.randomUUID(), source, "10000001");

		List<TransferResult> results = Parallel.together(10, i -> () -> transferMoney.transfer(command), LIMIT);

		assertThat(results).containsOnly(results.get(0));
		assertThat(results.get(0)).isInstanceOf(TransferResult.Rejected.class);
		assertThat(db.transfers(customer)).isEqualTo(1);
		assertThat(db.balance(source)).isEqualByComparingTo("10000000");
	}

}

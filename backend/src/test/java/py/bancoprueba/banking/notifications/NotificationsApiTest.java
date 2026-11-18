package py.bancoprueba.banking.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.OutboxDb;
import py.bancoprueba.banking.support.TestTokens;
import py.bancoprueba.banking.transfers.application.usecases.RelayOutboxUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code GET /api/v1/notifications} end to end: real filter chain, real relay, SQL Server, and the OpenAPI contract. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class NotificationsApiTest {

	private static final String NOTIFICATIONS = "/api/v1/notifications";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private RelayOutboxUseCase relay;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	private OutboxDb outbox;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		outbox = new OutboxDb(jdbc, json);
	}

	private String login(String username, String password) throws Exception {
		String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("username", username, "password", password))))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return "Bearer " + json.readTree(body).get("accessToken").asString();
	}

	private ResultActions list(String authorization, String query) throws Exception {
		var request = get(NOTIFICATIONS + query);
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		return mvc.perform(request);
	}

	/**
	 * The whole path through HTTP: one customer transfers, the relay runs, the other one reads its notice. It uses fresh
	 * committed customers and not the seed ones: a committed transfer would change the balances that the account tests expect.
	 */
	@Test
	void aCustomerTransfersOverHttpAndTheReceiverSeesTheNoticeAfterTheRelayRuns() throws Exception {
		outbox.settleAll();
		UUID sender = db.customer();
		UUID receiver = db.customer();
		Account source = db.account(sender, "PYG", "5000000");
		Account destination = db.account(receiver, "PYG", "0");
		int amount = 2000 + ThreadLocalRandom.current().nextInt(7000);
		String expected = "Recibiste PYG " + String.format("%,d", amount).replace(',', '.') + " de ****"
				+ source.number().substring(source.number().length() - 4) + ".";
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("sourceAccountId", source.id().toString());
		body.put("destinationAccountNumber", destination.number());
		body.put("amount", String.valueOf(amount));
		mvc.perform(post("/api/v1/transfers").contentType(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.AUTHORIZATION, TestTokens.customer(encoder, sender, "sender"))
			.header("Idempotency-Key", UUID.randomUUID().toString())
			.content(json.writeValueAsString(body))).andExpect(status().isCreated());
		String receiverToken = TestTokens.customer(encoder, receiver, "receiver");

		// Before the relay runs there is no notice yet (it is asynchronous).
		list(receiverToken, "").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		relay.runOnce();

		String response = list(receiverToken, "").andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].message").value(expected))
			.andReturn().getResponse().getContentAsString();
		JsonNode first = json.readTree(response).get(0);
		assertThat(first.get("id").asString()).isNotBlank();
		assertThat(first.get("createdAt").asString()).isNotBlank();
		assertThat(response).doesNotContain(source.number()).doesNotContain(destination.number());
	}

	@Test
	void eachCustomerSeesOnlyItsOwnNoticesNewestFirst() throws Exception {
		outbox.settleAll();
		UUID sender = db.customer();
		UUID receiver = db.customer();
		UUID stranger = db.customer();
		Account source = db.account(sender, "PYG", "5000000");
		Account destination = db.account(receiver, "PYG", "0");
		transferMoney.transfer(new TransferCommand(sender, new IdempotencyKey(UUID.randomUUID()), source.id(),
				destination.number(), "1111", null));
		transferMoney.transfer(new TransferCommand(sender, new IdempotencyKey(UUID.randomUUID()), source.id(),
				destination.number(), "2222", null));
		relay.runOnce();

		String senderBody = list(TestTokens.customer(encoder, sender, "sender"), "").andExpect(status().isOk())
			.andExpect(conformsToContract()).andExpect(jsonPath("$.length()").value(2))
			.andReturn().getResponse().getContentAsString();
		assertThat(senderBody).contains("Enviaste PYG 2.222 a ****").doesNotContain("Recibiste");
		list(TestTokens.customer(encoder, receiver, "receiver"), "").andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].message").value("Recibiste PYG 2.222 de ****"
					+ source.number().substring(source.number().length() - 4) + "."))
			.andExpect(jsonPath("$[1].message").value("Recibiste PYG 1.111 de ****"
					+ source.number().substring(source.number().length() - 4) + "."));
		list(TestTokens.customer(encoder, stranger, "stranger"), "").andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void sizeLimitsTheListAndItIsBoundedBetween1And50() throws Exception {
		outbox.settleAll();
		UUID sender = db.customer();
		UUID receiver = db.customer();
		Account source = db.account(sender, "PYG", "5000000");
		Account destination = db.account(receiver, "PYG", "0");
		for (int i = 0; i < 3; i++) {
			transferMoney.transfer(new TransferCommand(sender, new IdempotencyKey(UUID.randomUUID()), source.id(),
					destination.number(), "1000", null));
		}
		relay.runOnce();
		String token = TestTokens.customer(encoder, receiver, "receiver");

		list(token, "?size=2").andExpect(status().isOk()).andExpect(conformsToContract())
			.andExpect(jsonPath("$.length()").value(2));
		list(token, "?size=50").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
		// These requests break the contract on purpose, so only the answer is checked (a problem+json 400).
		list(token, "?size=0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		list(token, "?size=51").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		list(token, "?size=abc").andExpect(status().isBadRequest());
	}

	@Test
	void anOperatorGetsAForbiddenAndNoTokenGetsAnUnauthorized() throws Exception {
		list(TestTokens.operator(encoder), "").andExpect(status().isForbidden()).andExpect(conformsToContract());
		list(null, "").andExpect(status().isUnauthorized());
	}

}

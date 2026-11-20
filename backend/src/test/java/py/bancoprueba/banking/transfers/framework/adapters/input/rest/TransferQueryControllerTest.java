package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.TestTokens;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GET /api/v1/transfers and /api/v1/transfers/{id} through the real filter chain, with committed data, against the
 * OpenAPI contract: ordering, pagination, ownership (a foreign transfer looks like a missing one) and roles.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TransferQueryControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	private CommittedAccounts db;

	private UUID customer;

	private UUID other;

	private String token;

	private Account source;

	private Account destination;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		other = db.customer();
		token = TestTokens.customer(encoder, customer, "tester");
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(other, "PYG", "0");
	}

	private Transfer transfer(UUID who, Account from, String toNumber, String amount) {
		TransferResult result = transferMoney.transfer(new TransferCommand(who, new IdempotencyKey(UUID.randomUUID()),
				from.id(), toNumber, amount, null));
		return switch (result) {
			case TransferResult.Completed completed -> completed.transfer();
			case TransferResult.Rejected rejected -> rejected.transfer();
			case TransferResult.KeyReused reused -> throw new AssertionError();
		};
	}

	private ResultActions get(String url, String authorization) throws Exception {
		var request = MockMvcRequestBuilders.get(url);
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		return mvc.perform(request);
	}

	// ---- list

	@Test
	void theListIsNewestFirstWithMaskedNumbersTheReasonAndOnlyMyTransfers() throws Exception {
		Transfer completed = transfer(customer, source, destination.number(), "1500000");
		Transfer rejected = transfer(customer, source, destination.number(), "4000000");
		Account theirSource = db.account(other, "PYG", "1000");
		transfer(other, theirSource, source.number(), "10");

		String body = get("/api/v1/transfers", token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.totalItems").value(2))
			.andExpect(jsonPath("$.totalPages").value(1))
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].id").value(rejected.id().toString()))
			.andExpect(jsonPath("$.items[0].status").value("RECHAZADA"))
			.andExpect(jsonPath("$.items[0].rejectionReason").value("INSUFFICIENT_FUNDS"))
			.andExpect(jsonPath("$.items[0].completedAt").isEmpty())
			.andExpect(jsonPath("$.items[0].creditedAmount").isEmpty())
			.andExpect(jsonPath("$.items[0].creditedCurrency").isEmpty())
			.andExpect(jsonPath("$.items[0].exchangeRate").isEmpty())
			.andExpect(jsonPath("$.items[0].rateSide").isEmpty())
			.andExpect(jsonPath("$.items[1].id").value(completed.id().toString()))
			.andExpect(jsonPath("$.items[1].status").value("COMPLETADA"))
			.andExpect(jsonPath("$.items[1].rejectionReason").isEmpty())
			.andExpect(jsonPath("$.items[1].reversedAt").isEmpty())
			.andExpect(jsonPath("$.items[1].reversedBy").isEmpty())
			.andExpect(jsonPath("$.items[1].sourceMaskedNumber").value("****" + source.number().substring(6)))
			.andExpect(jsonPath("$.items[1].destinationMaskedNumber").value("****" + destination.number().substring(6)))
			.andExpect(jsonPath("$.items[1].amount").value("1500000"))
			.andExpect(jsonPath("$.items[1].creditedAmount").value("1500000"))
			.andExpect(jsonPath("$.items[1].creditedCurrency").value("PYG"))
			.andExpect(jsonPath("$.items[1].exchangeRate").isEmpty())
			.andExpect(jsonPath("$.items[1].rateSide").isEmpty())
			.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain(source.number()).doesNotContain(destination.number());
	}

	@Test
	void aConvertedTransferShowsWhatWasCreditedAndTheRateInTheListAndInTheDetail() throws Exception {
		Account usd = db.account(other, "USD", "0.00");
		Transfer converted = transfer(customer, source, usd.number(), "1500000");

		get("/api/v1/transfers", token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.items[0].id").value(converted.id().toString()))
			.andExpect(jsonPath("$.items[0].amount").value("1500000"))
			.andExpect(jsonPath("$.items[0].creditedAmount").value("202.70"))
			.andExpect(jsonPath("$.items[0].creditedCurrency").value("USD"))
			.andExpect(jsonPath("$.items[0].exchangeRate").value("7400"))
			.andExpect(jsonPath("$.items[0].rateSide").value("SELL"));
		get("/api/v1/transfers/" + converted.id(), token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.creditedAmount").value("202.70"))
			.andExpect(jsonPath("$.exchangeRate").value("7400"));
	}

	@Test
	void theListIsPaginatedOnTheServer() throws Exception {
		Transfer first = transfer(customer, source, destination.number(), "1000");
		Transfer second = transfer(customer, source, destination.number(), "2000");
		Transfer third = transfer(customer, source, destination.number(), "3000");

		get("/api/v1/transfers?page=0&size=2", token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.totalItems").value(3))
			.andExpect(jsonPath("$.totalPages").value(2))
			.andExpect(jsonPath("$.items[0].id").value(third.id().toString()))
			.andExpect(jsonPath("$.items[1].id").value(second.id().toString()));
		get("/api/v1/transfers?page=1&size=2", token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.page").value(1))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].id").value(first.id().toString()));
		get("/api/v1/transfers?page=5&size=2", token).andExpect(status().isOk())
			.andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void aCustomerWithoutTransfersGetsAnEmptyPage() throws Exception {
		get("/api/v1/transfers", token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.items.length()").value(0))
			.andExpect(jsonPath("$.totalItems").value(0))
			.andExpect(jsonPath("$.totalPages").value(0));
	}

	@Test
	void anInvalidPageIsA400() throws Exception {
		// The request itself breaks the contract (size < 1), so only the answer is checked.
		get("/api/v1/transfers?size=0", token).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		get("/api/v1/transfers?size=101", token).andExpect(status().isBadRequest());
		get("/api/v1/transfers?page=-1", token).andExpect(status().isBadRequest());
	}

	// ---- detail

	@Test
	void theDetailOfAMyTransferShowsItsState() throws Exception {
		Transfer completed = transfer(customer, source, destination.number(), "1500000");

		get("/api/v1/transfers/" + completed.id(), token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.id").value(completed.id().toString()))
			.andExpect(jsonPath("$.status").value("COMPLETADA"))
			.andExpect(jsonPath("$.sourceMaskedNumber").value("****" + source.number().substring(6)));
	}

	@Test
	void aReversedTransferShowsWhenAndByWhomButNotTheReason() throws Exception {
		Transfer completed = transfer(customer, source, destination.number(), "1500000");
		reverseTransfer.reverse(new ReverseTransferCommand(completed.id(), "operador1", "dato personal"));

		String body = get("/api/v1/transfers/" + completed.id(), token).andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.status").value("REVERSADA"))
			.andExpect(jsonPath("$.reversedBy").value("operador1"))
			.andExpect(jsonPath("$.reversedAt").isNotEmpty())
			.andExpect(jsonPath("$.completedAt").isNotEmpty())
			.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("dato personal");
	}

	@Test
	void aForeignTransferLooksLikeAMissingOneAndIsAudited() throws Exception {
		Account theirSource = db.account(other, "PYG", "1000");
		Transfer foreign = transfer(other, theirSource, source.number(), "10");
		UUID missing = UUID.randomUUID();
		String correlation = UUID.randomUUID().toString();

		String foreignBody = mvc.perform(MockMvcRequestBuilders.get("/api/v1/transfers/" + foreign.id()).header(HttpHeaders.AUTHORIZATION, token)
			.header("X-Correlation-Id", correlation))
			.andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("TRANSFER_NOT_FOUND"))
			.andExpect(jsonPath("$.detail").value("No encontramos la transferencia."))
			.andReturn().getResponse().getContentAsString();
		String missingBody = get("/api/v1/transfers/" + missing, token).andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andReturn().getResponse().getContentAsString();

		// The same answer for both, apart from the path and the correlation id.
		JsonNode a = json.readTree(foreignBody);
		JsonNode b = json.readTree(missingBody);
		for (String field : List.of("type", "title", "status", "detail", "code")) {
			assertThat(a.get(field)).as(field).isEqualTo(b.get(field));
		}
		// Only the foreign attempt is audited, with the customer as the actor.
		Map<String, Object> event = jdbc.queryForMap(
				"SELECT action, actor, role, result FROM audit.tbq_audit_log WHERE resource = ? AND action = 'TRANSFER_ACCESS_DENIED'",
				"transfer:" + foreign.id());
		assertThat(event.get("action")).isEqualTo("TRANSFER_ACCESS_DENIED");
		assertThat(event.get("actor")).isEqualTo("tester");
		assertThat(event.get("role")).isEqualTo("CLIENTE");
		assertThat(event.get("result")).isEqualTo("NOT_FOUND");
		assertThat(db.auditEvents("transfer:" + missing)).isZero();
	}

	@Test
	void aMalformedIdIsA400() throws Exception {
		get("/api/v1/transfers/not-a-uuid", token).andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"));
	}

	// ---- roles

	@Test
	void theOperatorCannotUseTheCustomerEndpoints() throws Exception {
		String operator = TestTokens.operator(encoder);

		get("/api/v1/transfers", operator).andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		get("/api/v1/transfers/" + UUID.randomUUID(), operator).andExpect(status().isForbidden())
			.andExpect(conformsToContract());
	}

	@Test
	void withoutATokenItIsA401() throws Exception {
		get("/api/v1/transfers", null).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		get("/api/v1/transfers/" + UUID.randomUUID(), null).andExpect(status().isUnauthorized());
	}

}

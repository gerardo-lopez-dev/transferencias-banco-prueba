package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.LinkedHashMap;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.shared.framework.web.CorrelationId;
import py.bancoprueba.banking.support.LedgerFixtures;
import py.bancoprueba.banking.support.TestTokens;
import tools.jackson.databind.json.JsonMapper;

/**
 * POST /api/v1/transfers through the real filter chain, real tokens and a real SQL Server, and against the OpenAPI
 * contract. Each test runs in a transaction that rolls back, with its own customers and accounts.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TransferControllerTest {

	private static final String TRANSFERS = "/api/v1/transfers";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JwtEncoder encoder;

	private LedgerFixtures fixtures;

	private UUID customer;

	private UUID otherCustomer;

	private String token;

	private UUID source;

	private String sourceNumber;

	private UUID usdSource;

	private String destinationNumber;

	@BeforeEach
	void setUp() {
		fixtures = new LedgerFixtures(jdbc);
		customer = fixtures.customer();
		otherCustomer = fixtures.customer();
		token = TestTokens.customer(encoder, customer, "tester");
		sourceNumber = LedgerFixtures.randomNumber();
		source = fixtures.account(customer, "PYG", sourceNumber, "30000000", "ACTIVE");
		usdSource = fixtures.account(customer, "USD", LedgerFixtures.randomNumber(), "500.00", "ACTIVE");
		destinationNumber = LedgerFixtures.randomNumber();
		fixtures.account(otherCustomer, "PYG", destinationNumber, "1000", "ACTIVE");
	}

	private String body(UUID sourceId, String destination, String amount, String description) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("sourceAccountId", sourceId.toString());
		body.put("destinationAccountNumber", destination);
		body.put("amount", amount);
		if (description != null) {
			body.put("description", description);
		}
		return json.writeValueAsString(body);
	}

	private ResultActions transfer(String authorization, String key, String body, String correlation) throws Exception {
		var request = post(TRANSFERS).contentType(MediaType.APPLICATION_JSON).content(body);
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		if (key != null) {
			request.header("Idempotency-Key", key);
		}
		if (correlation != null) {
			request.header(CorrelationId.HEADER, correlation);
		}
		return mvc.perform(request);
	}

	private ResultActions transfer(String key, String body) throws Exception {
		return transfer(token, key, body, null);
	}

	private static String newKey() {
		return UUID.randomUUID().toString();
	}

	// ---- 201

	@Test
	void completedTransferGets201WithMaskedNumbersAndMovesTheMoney() throws Exception {
		String correlation = UUID.randomUUID().toString();
		String responseBody = transfer(token, newKey(), body(source, destinationNumber, "1500000", "Alquiler"), correlation)
			.andExpect(status().isCreated())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.status").value("COMPLETADA"))
			.andExpect(jsonPath("$.sourceMaskedNumber").value("****" + sourceNumber.substring(6)))
			.andExpect(jsonPath("$.destinationMaskedNumber").value("****" + destinationNumber.substring(6)))
			.andExpect(jsonPath("$.amount").value("1500000"))
			.andExpect(jsonPath("$.currency").value("PYG"))
			.andExpect(jsonPath("$.description").value("Alquiler"))
			.andExpect(jsonPath("$.createdAt").isNotEmpty())
			.andExpect(jsonPath("$.completedAt").isNotEmpty())
			.andReturn().getResponse().getContentAsString();

		assertThat(responseBody).doesNotContain(sourceNumber).doesNotContain(destinationNumber);
		assertThat(fixtures.balance(source)).isEqualByComparingTo("28500000");
		List<Map<String, Object>> events = jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE correlation_id = ?",
				correlation);
		assertThat(events).hasSize(1);
		assertThat(events.get(0).get("action")).isEqualTo("TRANSFER_COMPLETED");
		assertThat(events.get(0).get("actor")).isEqualTo("tester");
		assertThat(events.get(0).get("role")).isEqualTo("CLIENTE");
		assertThat(events.get(0).get("result")).isEqualTo("COMPLETADA");
		assertThat((String) events.get(0).get("resource")).startsWith("transfer:");
	}

	@Test
	void usdAmountKeepsItsTwoDecimals() throws Exception {
		String usdDestination = LedgerFixtures.randomNumber();
		fixtures.account(otherCustomer, "USD", usdDestination, "0", "ACTIVE");

		transfer(newKey(), body(usdSource, usdDestination, "10.5", null))
			.andExpect(status().isCreated())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.amount").value("10.50"))
			.andExpect(jsonPath("$.description").doesNotExist());
	}

	// ---- 422

	@Test
	void insufficientFundsIs422WithCodeAndTransferId() throws Exception {
		String correlation = UUID.randomUUID().toString();
		UUID poor = fixtures.account(customer, "PYG", LedgerFixtures.randomNumber(), "1000", "ACTIVE");
		transfer(token, newKey(), body(poor, destinationNumber, "1001", null), correlation)
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
			.andExpect(jsonPath("$.detail").value("Saldo insuficiente."))
			.andExpect(jsonPath("$.transferId").isNotEmpty())
			.andExpect(jsonPath("$.correlationId").value(correlation));

		assertThat(fixtures.balance(poor)).isEqualByComparingTo("1000");
		assertThat(jdbc.queryForObject("SELECT result FROM audit.tbq_audit_log WHERE correlation_id = ?", String.class,
				correlation)).isEqualTo("INSUFFICIENT_FUNDS");
	}

	@Test
	void dailyLimitExceededIs422() throws Exception {
		transfer(newKey(), body(source, destinationNumber, "20000001", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"))
			.andExpect(jsonPath("$.detail").value("Superaste el límite diario."))
			.andExpect(jsonPath("$.transferId").isNotEmpty());
	}

	@Test
	void unknownDestinationIs422() throws Exception {
		transfer(newKey(), body(source, "9999999999", "100", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("DESTINATION_NOT_FOUND"))
			.andExpect(jsonPath("$.detail").value("La cuenta de destino no existe."))
			.andExpect(jsonPath("$.transferId").isNotEmpty());
	}

	@Test
	void inactiveDestinationIs422() throws Exception {
		String inactive = LedgerFixtures.randomNumber();
		fixtures.account(otherCustomer, "PYG", inactive, "0", "INACTIVE");

		transfer(newKey(), body(source, inactive, "100", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("DESTINATION_INACTIVE"))
			.andExpect(jsonPath("$.detail").value("La cuenta de destino está inactiva."));
	}

	@Test
	void sameAccountIs422() throws Exception {
		transfer(newKey(), body(source, sourceNumber, "100", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("SAME_ACCOUNT"))
			.andExpect(jsonPath("$.detail").value("No podés transferir a la misma cuenta."));
	}

	@Test
	void pygToUsdIs201WithTheConversion() throws Exception {
		String usdDestination = LedgerFixtures.randomNumber();
		UUID usdAccount = fixtures.account(otherCustomer, "USD", usdDestination, "0", "ACTIVE");

		String responseBody = transfer(newKey(), body(source, usdDestination, "1500000", null))
			.andExpect(status().isCreated())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.status").value("COMPLETADA"))
			.andExpect(jsonPath("$.amount").value("1500000"))
			.andExpect(jsonPath("$.currency").value("PYG"))
			.andExpect(jsonPath("$.creditedAmount").value("202.70"))
			.andExpect(jsonPath("$.creditedCurrency").value("USD"))
			.andExpect(jsonPath("$.exchangeRate").value("7400"))
			.andExpect(jsonPath("$.rateSide").value("SELL"))
			.andReturn().getResponse().getContentAsString();

		assertThat(responseBody).doesNotContain(usdDestination);
		assertThat(fixtures.balance(source)).isEqualByComparingTo("28500000");
		assertThat(fixtures.balance(usdAccount)).isEqualByComparingTo("202.70");
	}

	@Test
	void usdToPygIs201AtTheBuyRate() throws Exception {
		transfer(newKey(), body(usdSource, destinationNumber, "100.00", null))
			.andExpect(status().isCreated())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.amount").value("100.00"))
			.andExpect(jsonPath("$.currency").value("USD"))
			.andExpect(jsonPath("$.creditedAmount").value("730000"))
			.andExpect(jsonPath("$.creditedCurrency").value("PYG"))
			.andExpect(jsonPath("$.exchangeRate").value("7300"))
			.andExpect(jsonPath("$.rateSide").value("BUY"));
	}

	@Test
	void sameCurrencyHasNoRateAndTheCreditedAmountIsTheAmount() throws Exception {
		transfer(newKey(), body(source, destinationNumber, "100", null))
			.andExpect(status().isCreated())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.creditedAmount").value("100"))
			.andExpect(jsonPath("$.creditedCurrency").value("PYG"))
			.andExpect(jsonPath("$.exchangeRate").isEmpty())
			.andExpect(jsonPath("$.rateSide").isEmpty());
	}

	@Test
	void anAmountThatConvertsToZeroIs422WithTheTransferId() throws Exception {
		String usdDestination = LedgerFixtures.randomNumber();
		fixtures.account(otherCustomer, "USD", usdDestination, "0", "ACTIVE");

		transfer(newKey(), body(source, usdDestination, "1", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("AMOUNT_TOO_SMALL"))
			.andExpect(jsonPath("$.detail").value("El monto es demasiado chico para convertirlo a la moneda del destino."))
			.andExpect(jsonPath("$.transferId").isNotEmpty());
		assertThat(fixtures.balance(source)).isEqualByComparingTo("30000000");
	}

	@Test
	void inactiveSourceIs422() throws Exception {
		UUID inactiveSource = fixtures.account(customer, "PYG", LedgerFixtures.randomNumber(), "1000", "INACTIVE");

		transfer(newKey(), body(inactiveSource, destinationNumber, "100", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("SOURCE_INACTIVE"))
			.andExpect(jsonPath("$.detail").value("La cuenta de origen está inactiva."));
	}

	@Test
	void sameKeyWithAnotherBodyIs422WithoutTransferId() throws Exception {
		String key = newKey();
		transfer(key, body(source, destinationNumber, "100", null)).andExpect(status().isCreated());

		transfer(key, body(source, destinationNumber, "200", null))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
			.andExpect(jsonPath("$.detail").value("La clave de idempotencia ya se usó con otros datos."))
			.andExpect(jsonPath("$.transferId").doesNotExist());
		assertThat(fixtures.balance(source)).isEqualByComparingTo("29999900");
	}

	@Test
	void repeatedRequestGetsTheSame201() throws Exception {
		String key = newKey();
		String request = body(source, destinationNumber, "100", "x");
		String first = transfer(key, request).andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString();

		String second = transfer(key, request).andExpect(status().isCreated()).andExpect(conformsToContract())
			.andReturn().getResponse().getContentAsString();

		assertThat(second).isEqualTo(first);
		assertThat(fixtures.balance(source)).isEqualByComparingTo("29999900");
	}

	// ---- 400

	@Test
	void missingKeyIs400() throws Exception {
		transfer(token, null, body(source, destinationNumber, "100", null), null)
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_MISSING"));
		assertThat(fixtures.balance(source)).isEqualByComparingTo("30000000");
	}

	@Test
	void keyThatIsNotAUuidIs400() throws Exception {
		transfer("not-a-uuid", body(source, destinationNumber, "100", null))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
	}

	@Test
	void zeroAmountIs400AndNothingIsRecorded() throws Exception {
		transfer(newKey(), body(source, destinationNumber, "0", null))
			.andExpect(status().isBadRequest())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.transferId").doesNotExist());
		assertThat(transferCount()).isZero();
	}

	@Test
	void decimalsInPygAre400() throws Exception {
		transfer(newKey(), body(source, destinationNumber, "100.50", null))
			.andExpect(status().isBadRequest())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		assertThat(transferCount()).isZero();
	}

	@Test
	void threeDecimalsInUsdAre400() throws Exception {
		transfer(newKey(), body(usdSource, destinationNumber, "10.555", null))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void badBodyFieldsAre400WithFieldErrors() throws Exception {
		transfer(newKey(), body(source, "123", "abc", "x".repeat(141)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors.length()").value(3));
		transfer(newKey(), "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		assertThat(transferCount()).isZero();
	}

	// ---- 404, 403, 401

	@Test
	void foreignSourceIs404AuditedAndNothingIsRecorded() throws Exception {
		UUID foreign = fixtures.account(otherCustomer, "PYG", LedgerFixtures.randomNumber(), "1000", "ACTIVE");
		String correlation = UUID.randomUUID().toString();

		transfer(token, newKey(), body(foreign, destinationNumber, "100", null), correlation)
			.andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

		assertThat(transferCount()).isZero();
		assertThat(jdbc.queryForObject("SELECT action FROM audit.tbq_audit_log WHERE correlation_id = ?", String.class,
				correlation)).isEqualTo("ACCOUNT_ACCESS_DENIED");
	}

	@Test
	void missingSourceIs404() throws Exception {
		transfer(newKey(), body(UUID.randomUUID(), destinationNumber, "100", null))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void operatorGets403() throws Exception {
		transfer(TestTokens.operator(encoder), newKey(), body(source, destinationNumber, "100", null), null)
			.andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void withoutTokenGets401() throws Exception {
		transfer(null, newKey(), body(source, destinationNumber, "100", null), null)
			.andExpect(status().isUnauthorized());
	}

	private int transferCount() {
		return jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_transfers WHERE customer_id = ?", Integer.class,
				customer.toString());
	}

}

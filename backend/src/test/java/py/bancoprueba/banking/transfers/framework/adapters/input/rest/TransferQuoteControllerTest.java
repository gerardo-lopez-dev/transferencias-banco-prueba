package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.LinkedHashMap;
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
 * POST /api/v1/transfers/quote through the real filter chain, real tokens and a real SQL Server, and against the
 * OpenAPI contract (RFC-012, task 5.3). A quote is read only: it never adds a transfer or an idempotency key.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TransferQuoteControllerTest {

	private static final String QUOTE = "/api/v1/transfers/quote";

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

	private UUID pygSource;

	private UUID usdSource;

	private String pygDestination;

	private String usdDestination;

	@BeforeEach
	void setUp() {
		fixtures = new LedgerFixtures(jdbc);
		customer = fixtures.customer();
		otherCustomer = fixtures.customer();
		token = TestTokens.customer(encoder, customer, "tester");
		pygSource = fixtures.account(customer, "PYG", LedgerFixtures.randomNumber(), "30000000", "ACTIVE");
		usdSource = fixtures.account(customer, "USD", LedgerFixtures.randomNumber(), "500.00", "ACTIVE");
		pygDestination = LedgerFixtures.randomNumber();
		fixtures.account(otherCustomer, "PYG", pygDestination, "1000", "ACTIVE");
		usdDestination = LedgerFixtures.randomNumber();
		fixtures.account(otherCustomer, "USD", usdDestination, "0", "ACTIVE");
	}

	private String body(UUID sourceId, String destination, String amount) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("sourceAccountId", sourceId.toString());
		body.put("destinationAccountNumber", destination);
		body.put("amount", amount);
		return json.writeValueAsString(body);
	}

	private ResultActions quote(String authorization, String body, String correlation) throws Exception {
		var request = post(QUOTE).contentType(MediaType.APPLICATION_JSON).content(body);
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		if (correlation != null) {
			request.header(CorrelationId.HEADER, correlation);
		}
		return mvc.perform(request);
	}

	private ResultActions quote(String body) throws Exception {
		return quote(token, body, null);
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
	}

	@Test
	void pygToUsdIsQuotedAtTheSellRateAndWritesNothing() throws Exception {
		int transfersBefore = count("transfers.tbq_transfers");
		int keysBefore = count("transfers.tbq_idempotency_keys");
		int auditBefore = count("audit.tbq_audit_log");

		String responseBody = quote(body(pygSource, usdDestination, "1500000"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.destinationMaskedNumber").value("****" + usdDestination.substring(6)))
			.andExpect(jsonPath("$.destinationCurrency").value("USD"))
			.andExpect(jsonPath("$.amount").value("1500000"))
			.andExpect(jsonPath("$.currency").value("PYG"))
			.andExpect(jsonPath("$.creditedAmount").value("202.70"))
			.andExpect(jsonPath("$.exchangeRate").value("7400"))
			.andExpect(jsonPath("$.rateSide").value("SELL"))
			.andReturn().getResponse().getContentAsString();

		assertThat(responseBody).doesNotContain(usdDestination);
		assertThat(count("transfers.tbq_transfers")).isEqualTo(transfersBefore);
		assertThat(count("transfers.tbq_idempotency_keys")).isEqualTo(keysBefore);
		assertThat(count("audit.tbq_audit_log")).isEqualTo(auditBefore);
		assertThat(fixtures.balance(pygSource)).isEqualByComparingTo("30000000");
	}

	@Test
	void usdToPygIsQuotedAtTheBuyRate() throws Exception {
		quote(body(usdSource, pygDestination, "100.00"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.destinationCurrency").value("PYG"))
			.andExpect(jsonPath("$.amount").value("100.00"))
			.andExpect(jsonPath("$.currency").value("USD"))
			.andExpect(jsonPath("$.creditedAmount").value("730000"))
			.andExpect(jsonPath("$.exchangeRate").value("7300"))
			.andExpect(jsonPath("$.rateSide").value("BUY"));
	}

	@Test
	void sameCurrencyHasNoRate() throws Exception {
		quote(body(pygSource, pygDestination, "1500000"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.creditedAmount").value("1500000"))
			.andExpect(jsonPath("$.exchangeRate").isEmpty())
			.andExpect(jsonPath("$.rateSide").isEmpty());
	}

	@Test
	void unknownDestinationIs422WithoutTransferId() throws Exception {
		int transfersBefore = count("transfers.tbq_transfers");
		int keysBefore = count("transfers.tbq_idempotency_keys");
		String correlation = UUID.randomUUID().toString();

		quote(token, body(pygSource, "9999999999", "100"), correlation)
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("DESTINATION_NOT_FOUND"))
			.andExpect(jsonPath("$.detail").value("La cuenta de destino no existe."))
			.andExpect(jsonPath("$.transferId").doesNotExist())
			.andExpect(jsonPath("$.correlationId").value(correlation));

		assertThat(count("transfers.tbq_transfers")).isEqualTo(transfersBefore);
		assertThat(count("transfers.tbq_idempotency_keys")).isEqualTo(keysBefore);
	}

	@Test
	void anAmountThatConvertsToZeroIs422() throws Exception {
		quote(body(pygSource, usdDestination, "1"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("AMOUNT_TOO_SMALL"))
			.andExpect(jsonPath("$.transferId").doesNotExist());
	}

	@Test
	void sameAccountIs422() throws Exception {
		String ownNumber = LedgerFixtures.randomNumber();
		UUID own = fixtures.account(customer, "PYG", ownNumber, "1000", "ACTIVE");

		quote(body(own, ownNumber, "100"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("SAME_ACCOUNT"))
			.andExpect(jsonPath("$.transferId").doesNotExist());
	}

	@Test
	void foreignSourceIs404AndAudited() throws Exception {
		UUID foreign = fixtures.account(otherCustomer, "PYG", LedgerFixtures.randomNumber(), "1000", "ACTIVE");
		String correlation = UUID.randomUUID().toString();

		quote(token, body(foreign, pygDestination, "100"), correlation)
			.andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

		assertThat(jdbc.queryForObject("SELECT action FROM audit.tbq_audit_log WHERE correlation_id = ?", String.class,
				correlation)).isEqualTo("ACCOUNT_ACCESS_DENIED");
	}

	@Test
	void badAmountsAndNumbersAre400() throws Exception {
		quote(body(pygSource, pygDestination, "100.50")).andExpect(status().isBadRequest())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		quote(body(pygSource, pygDestination, "0")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		quote(body(pygSource, "123", "abc")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.length()").value(2));
		quote("{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void operatorGets403() throws Exception {
		quote(TestTokens.operator(encoder), body(pygSource, pygDestination, "100"), null)
			.andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void withoutTokenGets401() throws Exception {
		quote(null, body(pygSource, pygDestination, "100"), null).andExpect(status().isUnauthorized());
	}

}

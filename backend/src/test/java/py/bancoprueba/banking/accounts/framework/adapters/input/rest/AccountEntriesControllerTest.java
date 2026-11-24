package py.bancoprueba.banking.accounts.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.LedgerFixtures;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code GET /api/v1/accounts/{id}/entries} through the real filter chain, the real database and the OpenAPI contract. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AccountEntriesControllerTest {

	private static final String ANA_PYG = "cccccccc-0000-0000-0000-000000000001";

	private static final String ANA_USD = "cccccccc-0000-0000-0000-000000000002";

	private static final String CARLOS_PYG = "cccccccc-0000-0000-0000-000000000003";

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final String[] FULL_NUMBERS = { "1000001234", "1000005678", "2000004321", "2000008765",
			"2000009999" };

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JdbcTemplate jdbc;

	private String bearer(String username, String password) throws Exception {
		String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("username", username, "password", password))))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return "Bearer " + json.readTree(body).get("accessToken").asString();
	}

	private ResultActions entries(String accountId, String query) throws Exception {
		return mvc.perform(get("/api/v1/accounts/" + accountId + "/entries" + query)
			.header(HttpHeaders.AUTHORIZATION, bearer("cliente1", "Cliente1!2026")));
	}

	@Test
	void firstPageOfTheSeedAccountHasTheRequestedSizeAndTotals() throws Exception {
		String body = entries(ANA_PYG, "?size=10").andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.items.length()").value(10))
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(10))
			.andExpect(jsonPath("$.totalItems").value(35))
			.andExpect(jsonPath("$.totalPages").value(4))
			.andReturn().getResponse().getContentAsString();

		JsonNode items = json.readTree(body).get("items");
		List<String> occurredAt = items.valueStream().map(item -> item.get("occurredAt").asString()).toList();
		assertThat(occurredAt).as("occurredAt, newest first").isSortedAccordingTo(Comparator.reverseOrder()).doesNotHaveDuplicates();
		assertThat(items.get(0).get("occurredAt").asString()).endsWith("Z");
		assertThat(body).doesNotContain(FULL_NUMBERS);
	}

	@Test
	void defaultsArePageZeroAndSizeTwenty() throws Exception {
		entries(ANA_PYG, "").andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.items.length()").value(20))
			.andExpect(jsonPath("$.page").value(0))
			.andExpect(jsonPath("$.size").value(20))
			.andExpect(jsonPath("$.totalPages").value(2));
	}

	@Test
	void pagesDoNotOverlap() throws Exception {
		List<String> first = ids(entries(ANA_PYG, "?page=0&size=10"));
		List<String> second = ids(entries(ANA_PYG, "?page=1&size=10"));

		assertThat(first).hasSize(10).doesNotContainAnyElementsOf(second);
	}

	@Test
	void everyEntryHasItsFieldsAndTransfersShowAMaskedCounterparty() throws Exception {
		String body = entries(ANA_PYG, "?size=100").andExpect(status().isOk()).andExpect(conformsToContract())
			.andReturn().getResponse().getContentAsString();

		JsonNode items = json.readTree(body).get("items");
		boolean withCounterparty = false;
		boolean withoutCounterparty = false;
		for (JsonNode item : items) {
			String id = item.get("id").asString();
			assertThat(id).as("entry id").isNotBlank();
			assertThat(item.get("type").asString()).as("entry %s type", id).isIn("DEBIT", "CREDIT");
			assertThat(item.get("amount").asString()).as("entry %s amount", id).matches("^[1-9]\\d*$");
			assertThat(item.get("balanceAfter").asString()).as("entry %s balanceAfter", id).matches("^\\d+$");
			assertThat(item.get("description").asString()).as("entry %s description", id).isNotBlank();
			if (item.get("counterpartyMaskedNumber").isNull()) {
				withoutCounterparty = true;
			}
			else {
				withCounterparty = true;
				assertThat(item.get("counterpartyMaskedNumber").asString()).as("entry %s counterparty", id).isEqualTo("****4321");
			}
		}
		assertThat(withCounterparty).isTrue();
		assertThat(withoutCounterparty).isTrue();
		assertThat(items.get(0).get("balanceAfter").asString()).isEqualTo("15000000");
	}

	@Test
	void usdAmountsHaveExactlyTwoDecimals() throws Exception {
		String body = entries(ANA_USD, "").andExpect(status().isOk()).andExpect(conformsToContract())
			.andReturn().getResponse().getContentAsString();

		for (JsonNode item : json.readTree(body).get("items")) {
			String id = item.get("id").asString();
			assertThat(item.get("amount").asString()).as("entry %s amount", id).matches("^\\d+\\.\\d{2}$");
			assertThat(item.get("balanceAfter").asString()).as("entry %s balanceAfter", id).matches("^\\d+\\.\\d{2}$");
		}
		assertThat(json.readTree(body).get("items").get(0).get("balanceAfter").asString()).isEqualTo("2500.00");
	}

	@Test
	void aPageBeyondTheEndIsEmptyButKeepsTheTotals() throws Exception {
		entries(ANA_PYG, "?page=50&size=10").andExpect(status().isOk()).andExpect(conformsToContract())
			.andExpect(jsonPath("$.items.length()").value(0))
			.andExpect(jsonPath("$.totalItems").value(35));
	}

	/** Paraguay day: 2026-11-10 runs from 03:00Z of the 10th to 03:00Z of the 11th (UTC-3). */
	@Test
	@Transactional
	void aWholeDayInParaguayTimeIsIncludedAndTheNeighboursAreNot() throws Exception {
		String token = bearer("cliente1", "Cliente1!2026");
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID account = fixtures.account(ANA, "PYG");
		fixtures.entry(account, "CREDIT", "1", "1", "9th 23:59", null, LocalDateTime.of(2026, 11, 10, 2, 59, 59));
		fixtures.entry(account, "CREDIT", "1", "2", "10th 00:00", null, LocalDateTime.of(2026, 11, 10, 3, 0, 0));
		fixtures.entry(account, "CREDIT", "1", "3", "10th 23:59", null, LocalDateTime.of(2026, 11, 11, 2, 59, 59));
		fixtures.entry(account, "CREDIT", "1", "4", "11th 00:00", null, LocalDateTime.of(2026, 11, 11, 3, 0, 0));

		mvc.perform(get("/api/v1/accounts/" + account + "/entries?from=2026-11-10&to=2026-11-10")
			.header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.totalItems").value(2))
			.andExpect(jsonPath("$.items[0].description").value("10th 23:59"))
			.andExpect(jsonPath("$.items[1].description").value("10th 00:00"));
		mvc.perform(get("/api/v1/accounts/" + account + "/entries?from=2026-11-11").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(jsonPath("$.totalItems").value(1))
			.andExpect(jsonPath("$.items[0].description").value("11th 00:00"));
		mvc.perform(get("/api/v1/accounts/" + account + "/entries?to=2026-11-09").header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(jsonPath("$.totalItems").value(1))
			.andExpect(jsonPath("$.items[0].description").value("9th 23:59"));
	}

	@Test
	void fromAfterToGets400() throws Exception {
		entries(ANA_PYG, "?from=2026-11-11&to=2026-11-10").andExpect(status().isBadRequest())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors[0].message").value("La fecha «desde» no puede ser posterior a «hasta»."));
	}

	/** These requests break the contract on purpose, so only the status and the problem body are checked. */
	@ParameterizedTest
	@ValueSource(strings = { "0", "101", "-1" })
	void sizeOutOfRangeGets400(String size) throws Exception {
		entries(ANA_PYG, "?size=" + size).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors[0].field").value("size"));
	}

	@Test
	void negativePageGets400() throws Exception {
		entries(ANA_PYG, "?page=-1").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors[0].field").value("page"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "?from=10-11-2026", "?to=not-a-date", "?from=2026-13-40", "?page=abc", "?size=ten" })
	void malformedParametersGet400(String query) throws Exception {
		entries(ANA_PYG, query).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	/** Required by the PDF: another customer's entries are a 404 identical to a non-existent account. */
	@Test
	void foreignAccountGivesTheSame404AsAMissingOne() throws Exception {
		var foreign = entries(CARLOS_PYG, "").andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"))
			.andReturn().getResponse();
		var missing = entries(UUID.randomUUID().toString(), "").andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andReturn().getResponse();

		assertThat(withoutVolatileFields(foreign.getContentAsString()))
			.isEqualTo(withoutVolatileFields(missing.getContentAsString()));
		assertThat(foreign.getContentAsString()).doesNotContain(FULL_NUMBERS).doesNotContain("****4321");
	}

	@Test
	void operatorGets403AndNoTokenGets401() throws Exception {
		mvc.perform(get("/api/v1/accounts/" + ANA_PYG + "/entries").header(HttpHeaders.AUTHORIZATION,
				bearer("operador1", "Operador1!2026")))
			.andExpect(status().isForbidden())
			.andExpect(conformsToContract());
		mvc.perform(get("/api/v1/accounts/" + ANA_PYG + "/entries")).andExpect(status().isUnauthorized());
	}

	private List<String> ids(ResultActions result) throws Exception {
		String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return json.readTree(body).get("items").valueStream().map(item -> item.get("id").asString()).toList();
	}

	private Map<String, Object> withoutVolatileFields(String body) {
		Map<String, Object> fields = new HashMap<>(json.convertValue(json.readTree(body), Map.class));
		fields.remove("correlationId");
		fields.remove("instance");
		return fields;
	}

}

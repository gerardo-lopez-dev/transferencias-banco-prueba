package py.bancoprueba.banking.accounts.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import py.bancoprueba.banking.TestcontainersConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Accounts endpoints end to end (real filter chain, real login, SQL Server) and against the OpenAPI contract. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AccountControllerTest {

	private static final String ACCOUNTS = "/api/v1/accounts";

	private static final String ANA_PYG = "cccccccc-0000-0000-0000-000000000001";

	private static final String CARLOS_PYG = "cccccccc-0000-0000-0000-000000000003";

	private static final String[] FULL_NUMBERS = { "1000001234", "1000005678", "2000004321", "2000008765",
			"2000009999" };

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	private String bearer(String username, String password) throws Exception {
		String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("username", username, "password", password))))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return "Bearer " + json.readTree(body).get("accessToken").asString();
	}

	@Test
	void customerListsExactlyItsOwnTwoAccountsMasked() throws Exception {
		String body = mvc.perform(get(ACCOUNTS).header(HttpHeaders.AUTHORIZATION, bearer("cliente1", "Cliente1!2026")))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].id").value(ANA_PYG))
			.andExpect(jsonPath("$[0].maskedNumber").value("****1234"))
			.andExpect(jsonPath("$[0].currency").value("PYG"))
			.andExpect(jsonPath("$[0].balance").value("15000000"))
			.andExpect(jsonPath("$[0].status").value("ACTIVE"))
			.andExpect(jsonPath("$[1].maskedNumber").value("****5678"))
			.andExpect(jsonPath("$[1].currency").value("USD"))
			.andExpect(jsonPath("$[1].balance").value("2500.00"))
			.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain(FULL_NUMBERS).doesNotContain("****4321");
	}

	@Test
	void inactiveAccountAppearsInTheListWithItsStatus() throws Exception {
		mvc.perform(get(ACCOUNTS).header(HttpHeaders.AUTHORIZATION, bearer("cliente2", "Cliente2!2026")))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.length()").value(3))
			.andExpect(jsonPath("$[1].status").value("INACTIVE"))
			.andExpect(jsonPath("$[1].balance").value("0"));
	}

	@Test
	void customerGetsItsOwnAccount() throws Exception {
		String body = mvc.perform(get(ACCOUNTS + "/" + ANA_PYG).header(HttpHeaders.AUTHORIZATION,
				bearer("cliente1", "Cliente1!2026")))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.id").value(ANA_PYG))
			.andExpect(jsonPath("$.maskedNumber").value("****1234"))
			.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain(FULL_NUMBERS);
	}

	@Test
	void operatorGets403() throws Exception {
		mvc.perform(get(ACCOUNTS).header(HttpHeaders.AUTHORIZATION, bearer("operador1", "Operador1!2026")))
			.andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void invalidUuidGets400() throws Exception {
		mvc.perform(get(ACCOUNTS + "/not-a-uuid").header(HttpHeaders.AUTHORIZATION,
				bearer("cliente1", "Cliente1!2026")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void withoutTokenGets401() throws Exception {
		mvc.perform(get(ACCOUNTS)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

	@Test
	void customerTokenWithoutCustomerClaimGets403() throws Exception {
		mvc.perform(get(ACCOUNTS).with(jwt().authorities(() -> "ROLE_CLIENTE")))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	/** Required by the PDF: another customer's account is a 404 identical to a non-existent one. */
	@Test
	void foreignAccountGivesTheSame404AsAMissingOne() throws Exception {
		String token = bearer("cliente1", "Cliente1!2026");

		var foreign = mvc.perform(get(ACCOUNTS + "/" + CARLOS_PYG).header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"))
			.andExpect(jsonPath("$.detail").value("No encontramos la cuenta solicitada."))
			.andReturn().getResponse();
		var missing = mvc.perform(get(ACCOUNTS + "/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, token))
			.andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andReturn().getResponse();

		assertThat(withoutVolatileFields(foreign.getContentAsString()))
			.isEqualTo(withoutVolatileFields(missing.getContentAsString()));
		assertThat(foreign.getContentType()).isEqualTo(missing.getContentType());
		assertThat(foreign.getContentAsString()).doesNotContain(FULL_NUMBERS).doesNotContain("8000000").doesNotContain("****4321");
	}

	/** correlationId and instance are the only fields that may differ between the two 404s. */
	private Map<String, Object> withoutVolatileFields(String body) {
		JsonNode node = json.readTree(body);
		Map<String, Object> fields = new HashMap<>(json.convertValue(node, Map.class));
		fields.remove("correlationId");
		fields.remove("instance");
		return fields;
	}

}

package py.bancoprueba.banking.accounts.framework.adapters.output.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.shared.framework.web.CorrelationId;
import tools.jackson.databind.json.JsonMapper;

/** The audit trail of accesses to foreign accounts, through the real filter chain and the real database. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AccountAccessAuditTest {

	private static final String CARLOS_PYG = "cccccccc-0000-0000-0000-000000000003";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper json;

	private String bearer(String username, String password) throws Exception {
		String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("username", username, "password", password))))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return "Bearer " + json.readTree(body).get("accessToken").asString();
	}

	private List<Map<String, Object>> events(String correlation) {
		return jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE correlation_id = ?", correlation);
	}

	@Test
	void foreignAccountLeavesOneEventEvenThoughTheResponseIs404() throws Exception {
		String correlation = UUID.randomUUID().toString();
		mvc.perform(get("/api/v1/accounts/" + CARLOS_PYG)
			.header(HttpHeaders.AUTHORIZATION, bearer("cliente1", "Cliente1!2026"))
			.header(CorrelationId.HEADER, correlation)).andExpect(status().isNotFound());

		List<Map<String, Object>> events = events(correlation);
		assertThat(events).hasSize(1);
		Map<String, Object> event = events.get(0);
		assertThat(event.get("action")).isEqualTo("ACCOUNT_ACCESS_DENIED");
		assertThat(event.get("actor")).isEqualTo("cliente1");
		assertThat(event.get("role")).isEqualTo("CLIENTE");
		assertThat(event.get("resource")).isEqualTo("account:" + CARLOS_PYG);
		assertThat(event.get("result")).isEqualTo("NOT_FOUND");
		assertThat(event.get("ip")).isEqualTo("127.0.0.1");
		assertThat(event.get("correlation_id")).isEqualTo(correlation);
	}

	@Test
	void missingAccountLeavesNoEvent() throws Exception {
		String correlation = UUID.randomUUID().toString();
		mvc.perform(get("/api/v1/accounts/" + UUID.randomUUID())
			.header(HttpHeaders.AUTHORIZATION, bearer("cliente1", "Cliente1!2026"))
			.header(CorrelationId.HEADER, correlation)).andExpect(status().isNotFound());

		assertThat(events(correlation)).isEmpty();
	}

	@Test
	void ownAccountLeavesNoEvent() throws Exception {
		String correlation = UUID.randomUUID().toString();
		mvc.perform(get("/api/v1/accounts/cccccccc-0000-0000-0000-000000000001")
			.header(HttpHeaders.AUTHORIZATION, bearer("cliente1", "Cliente1!2026"))
			.header(CorrelationId.HEADER, correlation)).andExpect(status().isOk());

		assertThat(events(correlation)).isEmpty();
	}

	@Test
	void noAuditColumnHoldsAFullAccountNumber() throws Exception {
		String correlation = UUID.randomUUID().toString();
		mvc.perform(get("/api/v1/accounts/" + CARLOS_PYG)
			.header(HttpHeaders.AUTHORIZATION, bearer("cliente1", "Cliente1!2026"))
			.header(CorrelationId.HEADER, correlation)).andExpect(status().isNotFound());

		String everything = jdbc.queryForList("SELECT * FROM audit.tbq_audit_log").toString();
		assertThat(everything).doesNotContain("1000001234", "1000005678", "2000004321", "2000008765", "2000009999");
	}

	@Test
	void foreignAccountEntriesLeaveOneEventAndAMissingAccountLeavesNone() throws Exception {
		String token = bearer("cliente1", "Cliente1!2026");
		String foreign = UUID.randomUUID().toString();
		String missing = UUID.randomUUID().toString();
		mvc.perform(get("/api/v1/accounts/" + CARLOS_PYG + "/entries").header(HttpHeaders.AUTHORIZATION, token)
			.header(CorrelationId.HEADER, foreign)).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/accounts/" + UUID.randomUUID() + "/entries").header(HttpHeaders.AUTHORIZATION, token)
			.header(CorrelationId.HEADER, missing)).andExpect(status().isNotFound());

		List<Map<String, Object>> events = events(foreign);
		assertThat(events).hasSize(1);
		assertThat(events.get(0).get("action")).isEqualTo("ACCOUNT_ACCESS_DENIED");
		assertThat(events.get(0).get("resource")).isEqualTo("account:" + CARLOS_PYG);
		assertThat(events.get(0).get("result")).isEqualTo("NOT_FOUND");
		assertThat(events(missing)).isEmpty();
	}

}

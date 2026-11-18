package py.bancoprueba.banking.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.shared.framework.web.CorrelationId;
import tools.jackson.databind.json.JsonMapper;

/** Login and role-denial audit trail, end to end through the real filter chain. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuditTrailTest {

	private static final String LOGIN = "/api/v1/auth/login";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper json;

	private MvcResult login(String username, String password, String correlation) throws Exception {
		return mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.header(CorrelationId.HEADER, correlation)
			.header("X-Forwarded-For", "1.2.3.4")
			.content(json.writeValueAsString(Map.of("username", username, "password", password)))).andReturn();
	}

	private List<Map<String, Object>> events(String correlation) {
		return jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE correlation_id = ?", correlation);
	}

	private static String newCorrelation() {
		return UUID.randomUUID().toString();
	}

	@Test
	void successfulLoginLeavesOneEvent() throws Exception {
		String correlation = newCorrelation();
		MvcResult result = login("cliente1", "Cliente1!2026", correlation);
		assertThat(result.getResponse().getStatus()).isEqualTo(200);

		List<Map<String, Object>> events = events(correlation);
		assertThat(events).hasSize(1);
		Map<String, Object> event = events.get(0);
		assertThat(event.get("action")).isEqualTo("LOGIN_SUCCEEDED");
		assertThat(event.get("actor")).isEqualTo("cliente1");
		assertThat(event.get("role")).isEqualTo("CLIENTE");
		assertThat(event.get("result")).isEqualTo("OK");
		assertThat(event.get("ip")).isEqualTo("127.0.0.1").isNotEqualTo("1.2.3.4");
		assertThat(event.get("occurred_at")).isNotNull();
	}

	@Test
	void failedLoginIsPersistedEvenThoughTheResponseIs401() throws Exception {
		String correlation = newCorrelation();
		MvcResult result = login("cliente1", "Incorrecta!999", correlation);
		assertThat(result.getResponse().getStatus()).isEqualTo(401);

		List<Map<String, Object>> events = events(correlation);
		assertThat(events).hasSize(1);
		assertThat(events.get(0).get("action")).isEqualTo("LOGIN_FAILED");
		assertThat(events.get(0).get("actor")).isEqualTo("cliente1");
		assertThat(events.get(0).get("result")).isEqualTo("INVALID_CREDENTIALS");
		assertThat(events.get(0).get("ip")).isNotEqualTo("1.2.3.4");
	}

	@Test
	void unknownUserIsAuditedWithTheInformedUsername() throws Exception {
		String correlation = newCorrelation();
		login("fantasma", "Cliente1!2026", correlation);
		List<Map<String, Object>> events = events(correlation);
		assertThat(events).hasSize(1);
		assertThat(events.get(0).get("actor")).isEqualTo("fantasma");
	}

	@Test
	void noEventContainsThePasswordOrTheToken() throws Exception {
		String okCorrelation = newCorrelation();
		String badCorrelation = newCorrelation();
		MvcResult ok = login("cliente1", "Cliente1!2026", okCorrelation);
		login("cliente1", "Incorrecta!999", badCorrelation);
		String token = json.readTree(ok.getResponse().getContentAsString()).get("accessToken").asString();

		for (String secret : List.of("Cliente1!2026", "Incorrecta!999", token)) {
			String everything = jdbc.queryForList("SELECT * FROM audit.tbq_audit_log").stream()
				.map(Object::toString)
				.collect(Collectors.joining("\n"));
			assertThat(everything).doesNotContain(secret);
		}
		assertThat(events(okCorrelation)).hasSize(1);
		assertThat(events(badCorrelation)).hasSize(1);
	}

	@Test
	void operatorOnAccountsIsForbiddenAndAudited() throws Exception {
		String token = json.readTree(login("operador1", "Operador1!2026", newCorrelation()).getResponse()
			.getContentAsString()).get("accessToken").asString();
		String correlation = newCorrelation();

		mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.header(CorrelationId.HEADER, correlation)).andExpect(status().isForbidden());

		List<Map<String, Object>> events = events(correlation);
		assertThat(events).hasSize(1);
		Map<String, Object> event = events.get(0);
		assertThat(event.get("action")).isEqualTo("ACCESS_DENIED");
		assertThat(event.get("actor")).isEqualTo("operador1");
		assertThat(event.get("role")).isEqualTo("OPERADOR");
		assertThat(event.get("resource")).isEqualTo("GET /api/v1/accounts");
		assertThat(event.get("result")).isEqualTo("DENIED");
		assertThat(jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE correlation_id = ?", correlation)
			.toString()).doesNotContain(token);
	}

}

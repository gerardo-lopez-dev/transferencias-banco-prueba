package py.bancoprueba.banking.authentication.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.shared.framework.web.CorrelationId;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Login throttle through the real HTTP stack (HU-02.4). It uses its own user, so the seed users are not left waiting. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuthThrottleTest {

	private static final String LOGIN = "/api/v1/auth/login";

	private final String USERNAME = "espera-" + UUID.randomUUID().toString().substring(0, 8);

	private static final String PASSWORD = "Cliente2!2026";

	private static final String[] FIELDS = { "type", "title", "status", "detail", "instance", "code" };

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper json;

	@BeforeEach
	void insertUser() {
		jdbc.update("""
				INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id, active)
				SELECT NEWID(), ?, password_hash, role, customer_id, 1
				FROM authentication.tbq_users WHERE username = N'cliente2'
				""", USERNAME);
	}

	@AfterEach
	void deleteUser() {
		jdbc.update("DELETE FROM authentication.tbq_users WHERE username = ?", USERNAME);
	}

	private MvcResult login(String username, String password, String correlation) throws Exception {
		return mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.header(CorrelationId.HEADER, correlation)
			.content(json.writeValueAsString(Map.of("username", username, "password", password)))).andReturn();
	}

	private void failTimes(int times) throws Exception {
		for (int i = 0; i < times; i++) {
			assertThat(login(USERNAME, "incorrecta", UUID.randomUUID().toString()).getResponse().getStatus())
				.isEqualTo(401);
		}
	}

	private JsonNode body(MvcResult result) throws Exception {
		return json.readTree(result.getResponse().getContentAsString());
	}

	@Test
	void duringTheWaitTheBodyIsIdenticalToAWrongPasswordAndToAnUnknownUser() throws Exception {
		failTimes(6);

		MvcResult correctDuringWait = login(USERNAME, PASSWORD, UUID.randomUUID().toString());
		MvcResult wrongDuringWait = login(USERNAME, "incorrecta", UUID.randomUUID().toString());
		MvcResult unknownUser = login("fantasma", PASSWORD, UUID.randomUUID().toString());

		for (MvcResult r : new MvcResult[] { correctDuringWait, wrongDuringWait, unknownUser }) {
			assertThat(r.getResponse().getStatus()).isEqualTo(401);
			assertThat(r.getResponse().getContentType()).startsWith("application/problem+json");
			assertThat(r.getResponse().getContentAsString()).doesNotContain("token", "accessToken");
		}
		JsonNode expected = body(unknownUser);
		for (MvcResult other : new MvcResult[] { correctDuringWait, wrongDuringWait }) {
			JsonNode actual = body(other);
			for (String field : FIELDS) {
				assertThat(actual.get(field)).as(field).isEqualTo(expected.get(field));
			}
			assertThat(actual.propertyNames()).containsExactlyInAnyOrderElementsOf(expected.propertyNames());
		}
	}

	@Test
	void theThrottledAttemptIsAuditedWithoutThePasswordAndDoesNotCount() throws Exception {
		failTimes(6);
		String correlation = UUID.randomUUID().toString();

		login(USERNAME, PASSWORD, correlation);

		List<Map<String, Object>> events = jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE correlation_id = ?",
				correlation);
		assertThat(events).hasSize(1);
		assertThat(events.get(0)).containsEntry("action", "LOGIN_THROTTLED")
			.containsEntry("actor", USERNAME)
			.containsEntry("result", "THROTTLED");
		assertThat(events.get(0).values().toString()).doesNotContain(PASSWORD);
		assertThat(jdbc.queryForObject("SELECT failed_logins FROM authentication.tbq_users WHERE username = ?",
				Integer.class, USERNAME)).isEqualTo(6);
		// The failure that started the wait is still a LOGIN_FAILED.
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM audit.tbq_audit_log WHERE actor = ? AND action = N'LOGIN_FAILED'", Integer.class,
				USERNAME)).isEqualTo(6);
	}

	@Test
	void fiveFailuresStillAllowTheCorrectPassword() throws Exception {
		failTimes(5);

		assertThat(login(USERNAME, PASSWORD, UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("SELECT failed_logins FROM authentication.tbq_users WHERE username = ?",
				Integer.class, USERNAME)).isZero();
	}

}

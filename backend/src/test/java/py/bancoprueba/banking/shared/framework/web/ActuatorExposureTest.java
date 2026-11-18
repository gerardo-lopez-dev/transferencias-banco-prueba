package py.bancoprueba.banking.shared.framework.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import py.bancoprueba.banking.TestcontainersConfiguration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Operations on a shared port (the MOCK test setup): health is public and says nothing about the internals; no
 * other Actuator endpoint is open. The management-port behavior (prometheus) is in {@code ManagementPortTest}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ActuatorExposureTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	@Test
	void anonymousHealthIsUpWithoutDetails() throws Exception {
		mvc.perform(get("/actuator/health"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("UP"))
			// "groups" only lists the names of the liveness and readiness probes.
			.andExpect(jsonPath("$.groups[0]").value("liveness"))
			.andExpect(jsonPath("$.components").doesNotExist())
			.andExpect(jsonPath("$.details").doesNotExist());
	}

	@Test
	void prometheusNeedsATokenWhenActuatorHasNoPortOfItsOwn() throws Exception {
		// Without management.server.port (as in these tests) nothing opens it: it stays behind the JWT rule.
		assertThat(mvc.perform(get("/actuator/prometheus")).andReturn().getResponse().getStatus()).isEqualTo(401);
	}

	@Test
	void envIsNotExposedToAnonymousNorToAnAuthenticatedUser() throws Exception {
		assertThat(mvc.perform(get("/actuator/env")).andReturn().getResponse().getStatus()).isEqualTo(401);

		String login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("username", "operador1", "password", "Operador1!2026"))))
			.andReturn().getResponse().getContentAsString();
		String token = json.readTree(login).get("accessToken").asString();
		for (String endpoint : new String[] { "env", "beans", "heapdump", "configprops", "metrics" }) {
			assertThat(mvc.perform(get("/actuator/" + endpoint).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andReturn().getResponse().getStatus()).as(endpoint).isEqualTo(404);
		}
	}

}

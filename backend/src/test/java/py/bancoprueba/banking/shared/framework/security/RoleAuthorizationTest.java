package py.bancoprueba.banking.shared.framework.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Role rules: accounts are CLIENTE only; login is public. Tokens come from the real login. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class RoleAuthorizationTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	private String tokenFor(String username, String password) throws Exception {
		String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return json.readTree(body).get("accessToken").asString();
	}

	@Test
	void operatorGets403ProblemOnAccounts() throws Exception {
		mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION,
				"Bearer " + tokenFor("operador1", "Operador1!2026")))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.correlationId").isNotEmpty());
	}

	@Test
	void customerIsNotRejectedByRoleRules() throws Exception {
		int status = mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION,
				"Bearer " + tokenFor("cliente1", "Cliente1!2026")))
			.andReturn().getResponse().getStatus();
		assertThat(status).isNotIn(401, 403);
	}

	@Test
	void loginIsPublic() throws Exception {
		int status = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"cliente1\",\"password\":\"mala\"}")).andReturn().getResponse().getStatus();
		assertThat(status).isEqualTo(401);
	}

}

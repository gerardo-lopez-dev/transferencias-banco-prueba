package py.bancoprueba.banking.authentication.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.authentication.framework.adapters.input.rest.request.LoginRequest;
import py.bancoprueba.banking.authentication.framework.adapters.input.rest.response.LoginResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

	private static final String LOGIN = "/api/v1/auth/login";

	private static final String PROBLEM_JSON = "application/problem+json";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JwtDecoder decoder;

	@Autowired
	private JsonMapper json;

	@BeforeEach
	void insertInactiveUser() {
		jdbc.update("""
				INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id, active)
				SELECT NEWID(), N'inactivo1', password_hash, role, customer_id, 0
				FROM authentication.tbq_users WHERE username = N'cliente2'
				""");
	}

	@AfterEach
	void deleteInactiveUser() {
		jdbc.update("DELETE FROM authentication.tbq_users WHERE username = N'inactivo1'");
	}

	private MvcResult login(String username, String password) throws Exception {
		return mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("username", username, "password", password)))).andReturn();
	}

	@Test
	void customerLoginReturnsTokenWithCustomerClaims() throws Exception {
		MvcResult result = mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"cliente1\",\"password\":\"Cliente1!2026\"}"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.tokenType").value("Bearer"))
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andExpect(jsonPath("$.username").value("cliente1"))
			.andExpect(jsonPath("$.role").value("CLIENTE"))
			.andReturn();
		Jwt jwt = decoder.decode(json.readTree(result.getResponse().getContentAsString()).get("accessToken").asString());
		assertThat(jwt.<String>getClaim("preferred_username")).isEqualTo("cliente1");
		assertThat(jwt.<String>getClaim("role")).isEqualTo("CLIENTE");
		assertThat(jwt.<String>getClaim("customer_id")).isEqualTo("11111111-1111-1111-1111-111111111111");
		assertThat(jwt.getSubject()).isEqualTo("aaaaaaaa-0000-0000-0000-000000000001");
		assertThat(jwt.getId()).isNotBlank();
	}

	@Test
	void operatorLoginReturnsTokenWithoutCustomerId() throws Exception {
		MvcResult result = mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"operador1\",\"password\":\"Operador1!2026\"}"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.role").value("OPERADOR"))
			.andReturn();
		Jwt jwt = decoder.decode(json.readTree(result.getResponse().getContentAsString()).get("accessToken").asString());
		assertThat(jwt.<String>getClaim("role")).isEqualTo("OPERADOR");
		assertThat(jwt.hasClaim("customer_id")).isFalse();
	}

	@Test
	void wrongPasswordUnknownUserAndInactiveUserGetIdenticalBodies() throws Exception {
		MvcResult wrongPassword = login("cliente1", "incorrecta");
		MvcResult unknownUser = login("fantasma", "Cliente1!2026");
		MvcResult inactiveUser = login("inactivo1", "Cliente2!2026");

		for (MvcResult r : new MvcResult[] { wrongPassword, unknownUser, inactiveUser }) {
			assertThat(r.getResponse().getStatus()).isEqualTo(401);
			assertThat(r.getResponse().getContentType()).startsWith(PROBLEM_JSON);
		}
		JsonNode expected = json.readTree(wrongPassword.getResponse().getContentAsString());
		assertThat(expected.get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
		assertThat(expected.get("detail").asString()).isEqualTo("Usuario o contraseña inválidos.");
		for (MvcResult other : new MvcResult[] { unknownUser, inactiveUser }) {
			JsonNode actual = json.readTree(other.getResponse().getContentAsString());
			for (String field : new String[] { "type", "title", "status", "detail", "instance", "code" }) {
				assertThat(actual.get(field)).as(field).isEqualTo(expected.get(field));
			}
		}
	}

	@Test
	void invalidCredentialsResponseConformsToContract() throws Exception {
		mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"cliente1\",\"password\":\"incorrecta\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void emptyFieldsReturn400WithFieldErrors() throws Exception {
		mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"\",\"password\":\"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors.length()").value(2));
	}

	@Test
	void tooLongFieldsReturn400() throws Exception {
		mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"" + "u".repeat(51) + "\",\"password\":\"" + "p".repeat(129) + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void missingBodyReturns400() throws Exception {
		mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void requestAndResponseToStringHideSecrets() {
		assertThat(new LoginRequest("u", "s3cret").toString()).doesNotContain("s3cret");
		assertThat(new LoginResponse("tok-123", "Bearer", 900, "u", py.bancoprueba.banking.authentication.domain.vo.Role.CLIENTE)
			.toString()).doesNotContain("tok-123");
	}

}

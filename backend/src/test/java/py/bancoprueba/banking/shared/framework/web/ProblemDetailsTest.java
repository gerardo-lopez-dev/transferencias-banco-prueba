package py.bancoprueba.banking.shared.framework.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import py.bancoprueba.banking.TestcontainersConfiguration;

@Import({ TestcontainersConfiguration.class, ProblemDetailsTest.TestEndpoints.class })
@SpringBootTest
@AutoConfigureMockMvc
class ProblemDetailsTest {

	private static final String PROBLEM_JSON = "application/problem+json";

	@Autowired
	private MockMvc mvc;

	@Test
	void validationErrorReturnsInvalidRequestWithFieldErrors() throws Exception {
		mvc.perform(post("/test/validation").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.detail").value("La solicitud tiene datos inválidos."))
			.andExpect(jsonPath("$.correlationId").isNotEmpty())
			.andExpect(jsonPath("$.errors[0].field").value("name"))
			.andExpect(jsonPath("$.errors[0].message").isNotEmpty());
	}

	@Test
	void unreadableBodyReturnsInvalidRequest() throws Exception {
		mvc.perform(post("/test/validation").contentType(MediaType.APPLICATION_JSON).content("{not json"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void unexpectedErrorReturnsGenericProblemWithoutTrace() throws Exception {
		mvc.perform(get("/test/boom").header("X-Correlation-Id", "boom-1"))
			.andExpect(status().isInternalServerError())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(header().string("X-Correlation-Id", "boom-1"))
			.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
			.andExpect(jsonPath("$.correlationId").value("boom-1"))
			.andExpect(content().string(not(containsString("Exception"))))
			.andExpect(content().string(not(containsString("at py."))))
			.andExpect(content().string(not(containsString("secret internal detail"))));
	}

	@Test
	void requestWithoutTokenToProtectedRouteReturns401Problem() throws Exception {
		var result = mvc.perform(get("/api/v1/accounts"))
			.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.detail").value("Necesitás iniciar sesión."))
			.andExpect(jsonPath("$.status").value(401))
			.andExpect(jsonPath("$.correlationId").isNotEmpty())
			.andReturn();
		assertThat(result.getResponse().getHeader("X-Correlation-Id")).isNotBlank();
	}

	@Test
	@WithMockUser
	void accessDeniedReturns403Problem() throws Exception {
		// Under the real chain: authenticated user, handler denies access.
		mvc.perform(get("/secure/forbidden"))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
			.andExpect(jsonPath("$.code").value("FORBIDDEN"))
			.andExpect(jsonPath("$.detail").value("No tenés permiso para esta operación."));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestEndpoints {

		@Bean
		@Order(0)
		SecurityFilterChain testChain(HttpSecurity http) {
			http.securityMatcher("/test/**")
				.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
				.csrf(AbstractHttpConfigurer::disable);
			return http.build();
		}

		@Bean
		TestController testController() {
			return new TestController();
		}

	}

	@RestController
	static class TestController {

		record Body(@NotBlank @Size(max = 10) String name) {
		}

		@PostMapping("/test/validation")
		String validate(@Valid @RequestBody Body body) {
			return "ok";
		}

		@GetMapping("/test/boom")
		String boom() {
			throw new RuntimeException("secret internal detail");
		}

		@GetMapping("/secure/forbidden")
		String forbidden() {
			throw new org.springframework.security.access.AccessDeniedException("nope");
		}

	}

}

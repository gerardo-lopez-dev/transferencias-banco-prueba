package py.bancoprueba.banking.shared.framework.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import py.bancoprueba.banking.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CorrelationIdFilterTest {

	private static final String HEADER = "X-Correlation-Id";

	@Autowired
	private MockMvc mvc;

	@Test
	void validClientValueIsKept() throws Exception {
		String response = mvc.perform(get("/actuator/health").header(HEADER, "abc-123-DEF"))
			.andExpect(status().isOk())
			.andReturn().getResponse().getHeader(HEADER);
		assertThat(response).isEqualTo("abc-123-DEF");
	}

	@Test
	void missingValueIsGenerated() throws Exception {
		String response = mvc.perform(get("/actuator/health"))
			.andExpect(status().isOk())
			.andReturn().getResponse().getHeader(HEADER);
		assertThat(response).isNotBlank();
		assertThat(UUID.fromString(response)).isNotNull();
	}

	@Test
	void maliciousOrOversizedValueIsReplaced() throws Exception {
		for (String bad : new String[] { "abc\r\nX: y", "a".repeat(65), "has space", "" }) {
			String response = mvc.perform(get("/actuator/health").header(HEADER, bad))
				.andReturn().getResponse().getHeader(HEADER);
			assertThat(response).isNotEqualTo(bad);
			assertThat(UUID.fromString(response)).isNotNull();
		}
	}

	@Test
	void mdcIsClearedAfterTheRequest() throws Exception {
		mvc.perform(get("/actuator/health").header(HEADER, "keep-me"));
		assertThat(CorrelationId.current()).isEmpty();
	}

}

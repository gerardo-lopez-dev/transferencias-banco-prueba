package py.bancoprueba.banking.claims.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.framework.adapters.output.rules.RuleBasedClaimClassifier;
import py.bancoprueba.banking.shared.framework.web.CorrelationId;
import py.bancoprueba.banking.support.TestTokens;
import tools.jackson.databind.json.JsonMapper;

/**
 * POST /api/v1/claims/classify through the real filter chain, real tokens, a real SQL Server (for the audit) and the
 * OpenAPI contract. The test configuration replaces the primary classifier with a recorder that answers like the
 * simulated one, so the test also proves what a classifier receives (the PDF test «masking before the LLM»).
 */
@Import({ TestcontainersConfiguration.class, ClaimControllerTest.RecordingClassifierConfiguration.class })
@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class ClaimControllerTest {

	private static final String CLASSIFY = "/api/v1/claims/classify";

	private static final String SENSITIVE_CLAIM = "No reconozco un débito de mi tarjeta. Mi CI es 4.567.890, mi cuenta "
			+ "1000001234, tarjeta 4111 1111 1111 1111, escribime a ana@mail.com o al 0981 123 456.";

	private static final List<String> SENSITIVE_DATA = List.of("4.567.890", "1000001234", "4111 1111 1111 1111",
			"ana@mail.com", "0981 123 456");

	/** What every classifier call received, in the order it happened. */
	static final List<String> RECEIVED = new CopyOnWriteArrayList<>();

	@TestConfiguration(proxyBeanMethods = false)
	static class RecordingClassifierConfiguration {

		@Bean("primaryClaimClassifier")
		@Primary
		ClaimClassifier recordingClassifier() {
			RuleBasedClaimClassifier rules = new RuleBasedClaimClassifier();
			return new ClaimClassifier() {
				@Override
				public ClaimClassification classify(MaskedClaimText text) {
					RECEIVED.add(text.value());
					return rules.classify(text);
				}

				@Override
				public ClassificationSource source() {
					return ClassificationSource.SIMULATED;
				}
			};
		}

	}

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JsonMapper json;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JwtEncoder encoder;

	private String customer;

	@BeforeEach
	void setUp() {
		RECEIVED.clear();
		customer = TestTokens.customer(encoder, UUID.randomUUID(), "cliente-test");
	}

	private ResultActions classify(String authorization, String body, String correlation) throws Exception {
		var request = post(CLASSIFY).contentType(MediaType.APPLICATION_JSON).content(body);
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		if (correlation != null) {
			request.header(CorrelationId.HEADER, correlation);
		}
		return mvc.perform(request);
	}

	private String body(String text) throws Exception {
		return json.writeValueAsString(Map.of("text", text));
	}

	@Test
	void classifiesAFraudClaimWithExactlyThreeKeysAndTheSourceHeader() throws Exception {
		String correlation = UUID.randomUUID().toString();

		String responseBody = classify(customer,
				body("No reconozco un débito de mi tarjeta, creo que me la robaron"), correlation)
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(header().string("X-Classifier-Source", "SIMULATED"))
			.andExpect(jsonPath("$.categoria").value("FRAUDE"))
			.andExpect(jsonPath("$.prioridad").value("ALTA"))
			.andExpect(jsonPath("$.resumen").isNotEmpty())
			.andReturn().getResponse().getContentAsString();

		assertThat(json.readTree(responseBody).propertyNames()).containsExactlyInAnyOrder("categoria", "prioridad", "resumen");
	}

	@Test
	void auditsTheClassificationWithoutTheText() throws Exception {
		String correlation = UUID.randomUUID().toString();

		classify(customer, body(SENSITIVE_CLAIM), correlation).andExpect(status().isOk());

		List<Map<String, Object>> events = jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE correlation_id = ?",
				correlation);
		assertThat(events).hasSize(1);
		Map<String, Object> event = events.get(0);
		assertThat(event.get("action")).isEqualTo("CLAIM_CLASSIFIED");
		assertThat(event.get("actor")).isEqualTo("cliente-test");
		assertThat(event.get("role")).isEqualTo("CLIENTE");
		assertThat(event.get("resource")).isEqualTo("claim");
		assertThat(event.get("result")).isEqualTo("SIMULATED:FRAUDE:ALTA");
		assertThat(event.toString()).doesNotContain("reconozco", "[CUENTA]").doesNotContain(SENSITIVE_DATA.toArray(String[]::new));
	}

	@Test
	void theClassifierReceivesTheMaskedTextNeverTheOriginal() throws Exception {
		classify(customer, body(SENSITIVE_CLAIM), null).andExpect(status().isOk());

		assertThat(RECEIVED).hasSize(1);
		assertThat(RECEIVED.get(0)).doesNotContain(SENSITIVE_DATA.toArray(String[]::new))
			.contains("[DOCUMENTO]", "[CUENTA]", "[TARJETA]", "[CORREO]", "[TELEFONO]")
			.contains("No reconozco un débito");
	}

	@Test
	void theResponseDoesNotEchoTheSensitiveData() throws Exception {
		String responseBody = classify(customer, body(SENSITIVE_CLAIM), null).andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();

		assertThat(responseBody).doesNotContain(SENSITIVE_DATA.toArray(String[]::new));
	}

	@Test
	void noLogLineHasTheClaimTextOrItsSensitiveData(CapturedOutput output) throws Exception {
		classify(customer, body(SENSITIVE_CLAIM), UUID.randomUUID().toString()).andExpect(status().isOk());
		// A rejected text must not be echoed either.
		classify(customer, body("zq-corto"), null).andExpect(status().isBadRequest());

		List<String> forbidden = new ArrayList<>(SENSITIVE_DATA);
		forbidden.addAll(List.of("No reconozco", "me la robaron", "[CUENTA]", "[TARJETA]", "zq-corto"));
		assertThat(output.getAll()).doesNotContain(forbidden.toArray(String[]::new));
	}

	@Test
	void aTextShorterThanTenCharactersIsA400() throws Exception {
		classify(customer, body("corto"), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
			.andExpect(jsonPath("$.errors[0].field").value("text"));
		assertThat(RECEIVED).isEmpty();
	}

	@Test
	void aTextLongerThan2000CharactersIsA400() throws Exception {
		classify(customer, body("a".repeat(2001)), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		classify(customer, body("a".repeat(2000)), null).andExpect(status().isOk());
	}

	@Test
	void aTextOfSpacesIsA400() throws Exception {
		classify(customer, body(" ".repeat(50)), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		classify(customer, body("     abc     "), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	@Test
	void aMissingOrNullTextOrAnUnreadableBodyIsA400() throws Exception {
		classify(customer, "{}", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		classify(customer, "{\"text\":null}", null).andExpect(status().isBadRequest());
		classify(customer, "not json", null).andExpect(status().isBadRequest());
	}

	@Test
	void anOperatorGets403() throws Exception {
		classify(TestTokens.operator(encoder), body(SENSITIVE_CLAIM), null).andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		assertThat(RECEIVED).isEmpty();
	}

	@Test
	void withoutATokenItIsA401() throws Exception {
		classify(null, body(SENSITIVE_CLAIM), null).andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}

}

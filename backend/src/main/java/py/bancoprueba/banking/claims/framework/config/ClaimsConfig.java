package py.bancoprueba.banking.claims.framework.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;

import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.domain.vo.SensitiveDataMasker;
import py.bancoprueba.banking.claims.framework.adapters.output.llm.ClaudeClaimClassifier;
import py.bancoprueba.banking.claims.framework.adapters.output.rules.RuleBasedClaimClassifier;
import py.bancoprueba.banking.claims.framework.adapters.output.simulated.SimulatedClaimClassifier;

/**
 * Wires the claims module and chooses the primary classifier once, at startup (Strategy): Claude in {@code llm} mode
 * when {@code ANTHROPIC_API_KEY} exists, the simulated classifier otherwise. The rules are always the fallback.
 * The key is read from the environment and never logged.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClaimsProperties.class)
public class ClaimsConfig {

	private static final Logger log = LoggerFactory.getLogger(ClaimsConfig.class);

	static final String API_KEY_VARIABLE = "ANTHROPIC_API_KEY";

	@Bean
	SensitiveDataMasker sensitiveDataMasker() {
		return new SensitiveDataMasker();
	}

	/** The fallback ({@code FallbackClaimClassifier}): the only one of its type, so it is injected by type. */
	@Bean
	RuleBasedClaimClassifier ruleBasedClaimClassifier() {
		return new RuleBasedClaimClassifier();
	}

	@Bean
	@Primary
	ClaimClassifier primaryClaimClassifier(ClaimsProperties properties, Environment environment,
			RuleBasedClaimClassifier rules) {
		String apiKey = environment.getProperty(API_KEY_VARIABLE, "");
		if (properties.mode() == ClaimsProperties.Mode.SIMULATED) {
			log.info("claims classifier: SIMULATED (mode simulated)");
			return new SimulatedClaimClassifier(rules);
		}
		if (apiKey.isBlank()) {
			log.warn("claims classifier: SIMULATED (no {})", API_KEY_VARIABLE);
			return new SimulatedClaimClassifier(rules);
		}
		ClaimsProperties.Llm llm = properties.llm();
		AnthropicClient client = AnthropicOkHttpClient.builder()
			.apiKey(apiKey)
			.baseUrl(llm.baseUrl())
			.timeout(llm.timeout())
			// The SDK retries twice by default: the total time could be three times the timeout, more than the BFF waits.
			.maxRetries(0)
			.build();
		log.info("claims classifier: LLM ({})", llm.model());
		return new ClaudeClaimClassifier(client, llm.model(), llm.maxTokens());
	}

}

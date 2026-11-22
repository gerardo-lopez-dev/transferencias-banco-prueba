package py.bancoprueba.banking.claims.framework.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.framework.adapters.output.llm.ClaudeClaimClassifier;
import py.bancoprueba.banking.claims.framework.adapters.output.simulated.SimulatedClaimClassifier;

/** The typed settings are validated at startup (J4), and the primary classifier is chosen once. */
class ClaimsPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(UserConfigurations.of(ClaimsConfig.class));

	private static final String[] VALID = { "banking.claims.llm.model=claude-opus-5-5", "banking.claims.llm.timeout=PT6S",
			"banking.claims.llm.max-tokens=1024", "banking.claims.llm.base-url=http://localhost:1" };

	@Test
	void bindsTheSettings() {
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=simulated").run(context -> {
			ClaimsProperties properties = context.getBean(ClaimsProperties.class);
			assertThat(properties.mode()).isEqualTo(ClaimsProperties.Mode.SIMULATED);
			assertThat(properties.llm().timeout()).isEqualTo(Duration.ofSeconds(6));
			assertThat(properties.llm().maxTokens()).isEqualTo(1024);
		});
	}

	@Test
	void aMissingModeFailsTheStartup() {
		runner.withPropertyValues(VALID).run(context -> assertThat(context).hasFailed());
	}

	@ParameterizedTest
	@ValueSource(strings = { "PT0S", "-PT1S", "PT9S", "PT30S" })
	void aTimeoutOutsideZeroAndNineSecondsFailsTheStartup(String timeout) {
		runner.withPropertyValues(VALID)
			.withPropertyValues("banking.claims.mode=llm", "banking.claims.llm.timeout=" + timeout)
			.run(context -> assertThat(context).as(timeout).hasFailed());
	}

	@Test
	void anInvalidModeOrMaxTokensFailsTheStartup() {
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=other")
			.run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=llm", "banking.claims.llm.max-tokens=0")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void llmModeWithoutAKeyStartsSimulated() {
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=llm").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(ClaimClassifier.class)).isInstanceOf(SimulatedClaimClassifier.class);
			assertThat(context.getBean(ClaimClassifier.class).source()).isEqualTo(ClassificationSource.SIMULATED);
		});
	}

	@Test
	void llmModeWithABlankKeyStartsSimulated() {
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=llm", "ANTHROPIC_API_KEY= ")
			.run(context -> assertThat(context.getBean(ClaimClassifier.class)).isInstanceOf(SimulatedClaimClassifier.class));
	}

	@Test
	void simulatedModeIgnoresTheKey() {
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=simulated", "ANTHROPIC_API_KEY=sk-test")
			.run(context -> assertThat(context.getBean(ClaimClassifier.class)).isInstanceOf(SimulatedClaimClassifier.class));
	}

	@Test
	void llmModeWithAKeyUsesClaude() {
		runner.withPropertyValues(VALID).withPropertyValues("banking.claims.mode=llm", "ANTHROPIC_API_KEY=sk-test")
			.run(context -> {
				assertThat(context.getBean(ClaimClassifier.class)).isInstanceOf(ClaudeClaimClassifier.class);
				assertThat(context.getBean(ClaimClassifier.class).source()).isEqualTo(ClassificationSource.LLM);
			});
	}

}

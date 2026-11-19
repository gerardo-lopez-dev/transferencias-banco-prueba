package py.bancoprueba.banking.authentication.framework.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import py.bancoprueba.banking.authentication.domain.vo.LoginThrottlePolicy;

/** The settings are checked at startup: an invalid value means the application does not start. */
class LoginThrottlePropertiesTest {

	private static final String PREFIX = "banking.authentication.login-throttle.";

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(AuthenticationConfig.class);

	@Test
	void validValuesBuildThePolicy() {
		runner.withPropertyValues(PREFIX + "free-attempts=5", PREFIX + "base-delay=PT30S", PREFIX + "max-delay=PT1H")
			.run(context -> assertThat(context.getBean(LoginThrottlePolicy.class))
				.isEqualTo(new LoginThrottlePolicy(5, Duration.ofSeconds(30), Duration.ofHours(1))));
	}

	@Test
	void negativeFreeAttemptsFailTheStartup() {
		runner.withPropertyValues(PREFIX + "free-attempts=-1", PREFIX + "base-delay=PT30S", PREFIX + "max-delay=PT1H")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void nonPositiveBaseDelayFailsTheStartup() {
		runner.withPropertyValues(PREFIX + "free-attempts=5", PREFIX + "base-delay=PT0S", PREFIX + "max-delay=PT1H")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void maxBelowBaseFailsTheStartup() {
		runner.withPropertyValues(PREFIX + "free-attempts=5", PREFIX + "base-delay=PT2M", PREFIX + "max-delay=PT1M")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void missingValuesFailTheStartup() {
		runner.withPropertyValues(PREFIX + "free-attempts=5").run(context -> assertThat(context).hasFailed());
	}

}

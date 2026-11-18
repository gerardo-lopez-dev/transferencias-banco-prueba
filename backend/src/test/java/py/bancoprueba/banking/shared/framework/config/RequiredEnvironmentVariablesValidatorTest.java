package py.bancoprueba.banking.shared.framework.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.env.OriginTrackedMapPropertySource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class RequiredEnvironmentVariablesValidatorTest {

	private final RequiredEnvironmentVariablesValidator validator = new RequiredEnvironmentVariablesValidator();

	@Test
	void failsNamingTheMissingVariables() {
		StandardEnvironment environment = environmentWith(Map.of(
				"spring.datasource.url", "${DB_URL}",
				"spring.datasource.password", "${DB_PASSWORD}"));

		assertThatIllegalStateException()
			.isThrownBy(() -> validator.onApplicationEvent(event(environment)))
			.withMessage("Missing required environment variables: DB_PASSWORD, DB_URL");
	}

	@Test
	void acceptsDefinedVariablesAndDefaults() {
		StandardEnvironment environment = environmentWith(Map.of(
				"spring.datasource.url", "${DB_URL}",
				"server.port", "${SERVER_PORT:8080}"));
		environment.getPropertySources().addFirst(new MapPropertySource("variables", Map.of("DB_URL", "jdbc:sqlserver://x")));

		assertThatCode(() -> validator.onApplicationEvent(event(environment))).doesNotThrowAnyException();
		assertThat(environment.getProperty("spring.datasource.url")).isEqualTo("jdbc:sqlserver://x");
	}

	private static StandardEnvironment environmentWith(Map<String, Object> fileProperties) {
		StandardEnvironment environment = new StandardEnvironment();
		environment.getPropertySources().addLast(new OriginTrackedMapPropertySource("application-prod.yml", fileProperties));
		return environment;
	}

	private static ApplicationEnvironmentPreparedEvent event(StandardEnvironment environment) {
		return new ApplicationEnvironmentPreparedEvent(new DefaultBootstrapContext(), new SpringApplication(), new String[0], environment);
	}

}

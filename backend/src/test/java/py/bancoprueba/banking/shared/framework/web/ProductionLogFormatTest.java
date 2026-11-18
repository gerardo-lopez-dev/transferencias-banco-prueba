package py.bancoprueba.banking.shared.framework.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Prod logs are structured JSON, so a CR/LF in a logged value cannot forge a log line (CONSTITUTION §II.6);
 * local keeps readable text. Logging is configured once per JVM, so a test cannot restart it with the prod
 * profile: this test pins the configuration, and the JSON output itself was checked by running the Docker
 * image with the prod profile.
 */
class ProductionLogFormatTest {

	private static String property(String file, String name) throws IOException {
		List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
		return sources.stream().map(source -> source.getProperty(name)).filter(java.util.Objects::nonNull)
			.map(Object::toString).findFirst().orElse(null);
	}

	@Test
	void prodWritesStructuredJsonToTheConsole() throws IOException {
		assertThat(property("application-prod.yml", "logging.structured.format.console")).isEqualTo("ecs");
	}

	@Test
	void localAndCommonConfigKeepReadableText() throws IOException {
		assertThat(property("application-local.yml", "logging.structured.format.console")).isNull();
		assertThat(property("application.yml", "logging.structured.format.console")).isNull();
	}

}

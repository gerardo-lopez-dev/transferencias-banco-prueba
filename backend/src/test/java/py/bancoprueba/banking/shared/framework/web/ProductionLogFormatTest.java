package py.bancoprueba.banking.shared.framework.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Prod logs are structured JSON, so a CR/LF in a logged value cannot forge a log line (CONSTITUTION §II.6);
 * local keeps readable text. Logging is configured once per JVM, so a test cannot restart it with the prod
 * profile: the first tests pin the configuration, and the last one drives the prod encoder itself (Spring Boot's
 * {@code StructuredLogEncoder} with format {@code ecs}, read from {@code application-prod.yml}) with a real request.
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

	@Test
	void theProdJsonLineCarriesTheCorrelationIdOfTheRequest() throws Exception {
		LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		Logger logger = context.getLogger("test.prod.log.format");
		ListAppender<ILoggingEvent> captured = new ListAppender<>();
		captured.setContext(context);
		captured.start();
		logger.addAppender(captured);
		try {
			MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
			request.addHeader(CorrelationId.HEADER, "front-1234-abcd");
			// The real filter puts the id in the MDC; the "controller" logs inside the chain, like production code.
			new CorrelationIdFilter().doFilter(request, new MockHttpServletResponse(),
					new MockFilterChain(new jakarta.servlet.http.HttpServlet() {
						@Override
						protected void service(jakarta.servlet.http.HttpServletRequest req,
								jakarta.servlet.http.HttpServletResponse res) {
							logger.info("accounts listed for {}", "someone");
						}
					}));

			assertThat(captured.list).hasSize(1);
			StructuredLogEncoder encoder = new StructuredLogEncoder();
			encoder.setContext(context);
			context.putObject(org.springframework.core.env.Environment.class.getName(), new MockEnvironment());
			encoder.setFormat(property("application-prod.yml", "logging.structured.format.console"));
			encoder.start();
			String line = new String(encoder.encode(captured.list.get(0)), StandardCharsets.UTF_8);

			assertThat(line).endsWith("\n").containsOnlyOnce("\n");
			assertThat(line).contains("\"correlationId\":\"front-1234-abcd\"")
				.contains("\"message\":\"accounts listed for someone\"");
		}
		finally {
			logger.detachAppender(captured);
		}
	}

}

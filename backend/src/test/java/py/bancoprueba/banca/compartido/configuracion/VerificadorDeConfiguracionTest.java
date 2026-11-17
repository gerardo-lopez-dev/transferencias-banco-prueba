package py.bancoprueba.banca.compartido.configuracion;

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

class VerificadorDeConfiguracionTest {

	private final VerificadorDeConfiguracion verificador = new VerificadorDeConfiguracion();

	@Test
	void fallaNombrandoLasVariablesQueFaltan() {
		StandardEnvironment entorno = entornoCon(Map.of(
				"spring.datasource.url", "${DB_URL}",
				"spring.datasource.password", "${DB_PASSWORD}"));

		assertThatIllegalStateException()
			.isThrownBy(() -> verificador.onApplicationEvent(evento(entorno)))
			.withMessage("Faltan variables de entorno requeridas: DB_PASSWORD, DB_URL");
	}

	@Test
	void aceptaVariablesDefinidasYValoresPorDefecto() {
		StandardEnvironment entorno = entornoCon(Map.of(
				"spring.datasource.url", "${DB_URL}",
				"server.port", "${SERVER_PORT:8080}"));
		entorno.getPropertySources().addFirst(new MapPropertySource("variables", Map.of("DB_URL", "jdbc:sqlserver://x")));

		assertThatCode(() -> verificador.onApplicationEvent(evento(entorno))).doesNotThrowAnyException();
		assertThat(entorno.getProperty("spring.datasource.url")).isEqualTo("jdbc:sqlserver://x");
	}

	private static StandardEnvironment entornoCon(Map<String, Object> propiedadesDelArchivo) {
		StandardEnvironment entorno = new StandardEnvironment();
		entorno.getPropertySources().addLast(new OriginTrackedMapPropertySource("application-prod.yml", propiedadesDelArchivo));
		return entorno;
	}

	private static ApplicationEnvironmentPreparedEvent evento(StandardEnvironment entorno) {
		return new ApplicationEnvironmentPreparedEvent(new DefaultBootstrapContext(), new SpringApplication(), new String[0], entorno);
	}

}

package py.bancoprueba.banca.compartido.configuracion;

import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.env.OriginTrackedMapPropertySource;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

/**
 * Falla al arrancar si un archivo de configuración usa una variable de entorno
 * sin valor por defecto que no está definida, y dice cuál falta (fail fast, ADR-013).
 * Sin esto, Spring deja el placeholder como texto y el error aparece después, sin
 * nombrar la variable.
 */
public class VerificadorDeConfiguracion implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

	/** `${NOMBRE}` sin `:valorPorDefecto`. */
	private static final Pattern VARIABLE_SIN_DEFECTO = Pattern.compile("\\$\\{([A-Za-z0-9_.]+)}");

	@Override
	public void onApplicationEvent(ApplicationEnvironmentPreparedEvent evento) {
		ConfigurableEnvironment entorno = evento.getEnvironment();
		Set<String> faltantes = new TreeSet<>();
		for (PropertySource<?> fuente : entorno.getPropertySources()) {
			if (fuente instanceof OriginTrackedMapPropertySource archivo) {
				for (String clave : archivo.getPropertyNames()) {
					Matcher variable = VARIABLE_SIN_DEFECTO.matcher(String.valueOf(archivo.getProperty(clave)));
					while (variable.find()) {
						if (!entorno.containsProperty(variable.group(1))) {
							faltantes.add(variable.group(1));
						}
					}
				}
			}
		}
		if (!faltantes.isEmpty()) {
			throw new IllegalStateException("Faltan variables de entorno requeridas: " + String.join(", ", faltantes));
		}
	}

}

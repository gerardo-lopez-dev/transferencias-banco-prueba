package py.bancoprueba.banking.shared.framework.config;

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
 * Fails on startup if a configuration file uses an environment variable without a
 * default value that is not defined, and names the missing one (fail fast, ADR-013).
 * Without this, Spring leaves the placeholder as text and the error shows up later,
 * without naming the variable.
 */
public class RequiredEnvironmentVariablesValidator implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

	/** `${NAME}` without a `:defaultValue`. */
	private static final Pattern VARIABLE_WITHOUT_DEFAULT = Pattern.compile("\\$\\{([A-Za-z0-9_.]+)}");

	@Override
	public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
		ConfigurableEnvironment environment = event.getEnvironment();
		Set<String> missing = new TreeSet<>();
		for (PropertySource<?> source : environment.getPropertySources()) {
			if (source instanceof OriginTrackedMapPropertySource file) {
				for (String key : file.getPropertyNames()) {
					Matcher variable = VARIABLE_WITHOUT_DEFAULT.matcher(String.valueOf(file.getProperty(key)));
					while (variable.find()) {
						if (!environment.containsProperty(variable.group(1))) {
							missing.add(variable.group(1));
						}
					}
				}
			}
		}
		if (!missing.isEmpty()) {
			throw new IllegalStateException("Missing required environment variables: " + String.join(", ", missing));
		}
	}

}

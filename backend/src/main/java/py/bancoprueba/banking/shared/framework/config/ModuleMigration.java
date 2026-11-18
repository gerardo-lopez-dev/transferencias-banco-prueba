package py.bancoprueba.banking.shared.framework.config;

import java.util.ArrayList;
import java.util.List;

/**
 * The Flyway setup of one module: its schema and the classpath locations of its scripts.
 */
public record ModuleMigration(String module, List<String> locations) {

	public static ModuleMigration of(String module, boolean seedEnabled) {
		List<String> locations = new ArrayList<>();
		locations.add("classpath:db/" + module + "/migration");
		if (seedEnabled) {
			locations.add("classpath:db/" + module + "/seed");
		}
		return new ModuleMigration(module, List.copyOf(locations));
	}

}

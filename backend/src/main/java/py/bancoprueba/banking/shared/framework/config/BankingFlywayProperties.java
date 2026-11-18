package py.bancoprueba.banking.shared.framework.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Per-module Flyway settings (ADR-021).
 *
 * @param modules     module names in dependency order; each one is also its SQL Server schema
 * @param seedEnabled whether the fictitious seed scripts (db/&lt;module&gt;/seed) run (never in prod)
 */
@ConfigurationProperties("banking.flyway")
public record BankingFlywayProperties(List<String> modules, boolean seedEnabled) {

	public BankingFlywayProperties {
		modules = modules == null ? List.of() : List.copyOf(modules);
	}

}

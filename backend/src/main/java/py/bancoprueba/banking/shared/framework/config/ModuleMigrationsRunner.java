package py.bancoprueba.banking.shared.framework.config;

import java.util.List;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;

/**
 * Migrates every module in order, each with its own schema and its own
 * {@code flyway_schema_history} table inside that schema (ADR-021).
 */
public class ModuleMigrationsRunner implements InitializingBean {

	private final DataSource dataSource;

	private final List<ModuleMigration> migrations;

	public ModuleMigrationsRunner(DataSource dataSource, List<ModuleMigration> migrations) {
		this.dataSource = dataSource;
		this.migrations = migrations;
	}

	@Override
	public void afterPropertiesSet() {
		for (ModuleMigration migration : migrations) {
			Flyway.configure()
				.dataSource(dataSource)
				.schemas(migration.module())
				.defaultSchema(migration.module())
				.createSchemas(true)
				.table("flyway_schema_history")
				.locations(migration.locations().toArray(String[]::new))
				.load()
				.migrate();
		}
	}

}

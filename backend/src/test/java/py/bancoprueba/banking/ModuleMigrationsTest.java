package py.bancoprueba.banking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.shared.config.ModuleMigration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ModuleMigrationsTest {

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ConfigurableListableBeanFactory beanFactory;

	@Test
	void authenticationHasItsOwnSuccessfulHistory() {
		List<Integer> versions = jdbc.queryForList(
				"SELECT CAST(version AS INT) FROM authentication.flyway_schema_history WHERE success = 1 AND version IS NOT NULL ORDER BY installed_rank",
				Integer.class);
		assertThat(versions).containsExactly(1, 2);
	}

	@Test
	void noHistoryTableInDbo() {
		assertThat(tableCount("dbo", "flyway_schema_history")).isZero();
	}

	@Test
	void tablesLiveInTheModuleSchema() {
		assertThat(tableCount("authentication", "tbq_customers")).isEqualTo(1);
		assertThat(tableCount("authentication", "tbq_users")).isEqualTo(1);
		assertThat(tableCount("dbo", "tbq_users")).isZero();
		assertThat(tableCount("dbo", "tbq_customers")).isZero();
	}

	@Test
	void entityManagerFactoryDependsOnTheMigrations() {
		assertThat(beanFactory.getDependenciesForBean("entityManagerFactory")).contains("moduleMigrationsRunner");
	}

	@Test
	void seedLocationOnlyWhenEnabled() {
		assertThat(ModuleMigration.of("authentication", true).locations())
			.containsExactly("classpath:db/authentication/migration", "classpath:db/authentication/seed");
		assertThat(ModuleMigration.of("authentication", false).locations())
			.containsExactly("classpath:db/authentication/migration")
			.doesNotContain("classpath:db/authentication/seed");
	}

	private int tableCount(String schema, String table) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
				Integer.class, schema, table);
	}

}

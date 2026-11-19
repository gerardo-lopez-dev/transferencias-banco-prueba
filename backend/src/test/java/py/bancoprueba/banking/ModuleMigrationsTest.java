package py.bancoprueba.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.shared.framework.config.ModuleMigration;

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
		assertThat(versions).containsExactly(1, 2, 3);
	}

	@Test
	void accountsHasItsOwnSuccessfulHistory() {
		// V3_1 is the ledger trigger, so versions are text ("3.1"), not integers.
		List<String> versions = jdbc.queryForList(
				"SELECT version FROM accounts.flyway_schema_history WHERE success = 1 AND version IS NOT NULL ORDER BY installed_rank",
				String.class);
		assertThat(versions).containsExactly("1", "2", "3", "3.1", "4");
		assertThat(tableCount("accounts", "tbq_ledger_entries")).isEqualTo(1);
		assertThat(tableCount("accounts", "tbq_accounts")).isEqualTo(1);
		assertThat(tableCount("dbo", "tbq_accounts")).isZero();
	}

	@Test
	void auditHasItsOwnSuccessfulHistory() {
		List<Integer> versions = jdbc.queryForList(
				"SELECT CAST(version AS INT) FROM audit.flyway_schema_history WHERE success = 1 AND version IS NOT NULL ORDER BY installed_rank",
				Integer.class);
		assertThat(versions).containsExactly(1, 2);
		assertThat(tableCount("audit", "tbq_audit_log")).isEqualTo(1);
		assertThat(tableCount("dbo", "tbq_audit_log")).isZero();
	}

	@Test
	void auditLogRejectsUpdateAndDelete() {
		jdbc.update("INSERT INTO audit.tbq_audit_log (occurred_at, actor, action, result) VALUES (SYSUTCDATETIME(), N'immutable-test', N'LOGIN_FAILED', N'X')");
		assertThatThrownBy(() -> jdbc.update("UPDATE audit.tbq_audit_log SET result = N'Y' WHERE actor = N'immutable-test'"))
			.hasMessageContaining("append-only");
		assertThatThrownBy(() -> jdbc.update("DELETE FROM audit.tbq_audit_log WHERE actor = N'immutable-test'"))
			.hasMessageContaining("append-only");
		assertThat(jdbc.queryForList("SELECT result FROM audit.tbq_audit_log WHERE actor = N'immutable-test'", String.class))
			.containsExactly("X");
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

package py.bancoprueba.banking.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;

/** The accounts schema, its seed and the CHECK constraints that protect the money rules. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AccountsSchemaTest {

	private static final String ANA = "11111111-1111-1111-1111-111111111111";

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void seedLoadsFiveAccountsOfTwoCustomers() {
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT account_number, currency, balance, status FROM accounts.tbq_accounts WHERE account_number LIKE '1000%' OR account_number LIKE '2000%' ORDER BY account_number");
		// Seed numbers only: concurrency tests commit their own accounts (random numbers from 3000000000).
		assertThat(rows).hasSize(5);
		assertThat(rows).extracting(row -> row.get("account_number"))
			.containsExactly("1000001234", "1000005678", "2000004321", "2000008765", "2000009999");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts.tbq_accounts WHERE customer_id = ?",
				Integer.class, ANA)).isEqualTo(2);
		assertThat(jdbc.queryForObject("SELECT status FROM accounts.tbq_accounts WHERE account_number = '2000009999'",
				String.class)).isEqualTo("INACTIVE");
	}

	@Test
	void databaseRejectsANegativeBalance() {
		assertThatThrownBy(() -> insert("9000000001", "PYG", new BigDecimal("-1")))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_accounts_balance");
	}

	@Test
	void databaseRejectsDecimalsInPyg() {
		assertThatThrownBy(() -> insert("9000000002", "PYG", new BigDecimal("100.50")))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_accounts_scale");
	}

	@Test
	void databaseRejectsMoreThanTwoDecimalsInUsd() {
		assertThatThrownBy(() -> insert("9000000003", "USD", new BigDecimal("1.0050")))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_accounts_scale");
	}

	@Test
	void databaseRejectsAccountOfAnUnknownCustomer() {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO accounts.tbq_accounts (id, customer_id, account_number, currency, balance, status) VALUES (?, ?, '9000000004', 'PYG', 0, 'ACTIVE')",
				UUID.randomUUID().toString(), UUID.randomUUID().toString()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private void insert(String number, String currency, BigDecimal balance) {
		jdbc.update(
				"INSERT INTO accounts.tbq_accounts (id, customer_id, account_number, currency, balance, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
				UUID.randomUUID().toString(), ANA, number, currency, balance);
	}

}

package py.bancoprueba.banking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class SeedDataTest {

	private static final String HASH_PREFIX = "{argon2}$argon2id$v=19$m=19456,t=2,p=1$";

	private static final Map<String, String> PASSWORDS = Map.of(
			"cliente1", "Cliente1!2026",
			"cliente2", "Cliente2!2026",
			"operador1", "Operador1!2026");

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void seedsThreeUsersWithTheirRoles() {
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM authentication.tbq_users", Integer.class)).isEqualTo(3);

		for (String username : new String[] { "cliente1", "cliente2" }) {
			Map<String, Object> row = jdbc.queryForMap(
					"SELECT role, customer_id FROM authentication.tbq_users WHERE username = ?", username);
			assertThat(row.get("role")).as(username).isEqualTo("CLIENTE");
			assertThat(row.get("customer_id")).as(username).isNotNull();
		}

		Map<String, Object> operator = jdbc.queryForMap(
				"SELECT role, customer_id FROM authentication.tbq_users WHERE username = ?", "operador1");
		assertThat(operator.get("role")).isEqualTo("OPERADOR");
		assertThat(operator.get("customer_id")).isNull();
	}

	@Test
	void storesOnlyArgon2idHashes() {
		for (Map<String, Object> row : jdbc.queryForList("SELECT username, password_hash FROM authentication.tbq_users")) {
			String hash = (String) row.get("password_hash");
			assertThat(hash).as("%s", row.get("username")).startsWith(HASH_PREFIX);
			PASSWORDS.values().forEach(password -> assertThat(hash).as("%s", row.get("username")).doesNotContain(password));
		}
	}

	@Test
	void eachSeedPasswordMatchesItsHash() {
		Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
		PASSWORDS.forEach((username, password) -> {
			String stored = jdbc.queryForObject(
					"SELECT password_hash FROM authentication.tbq_users WHERE username = ?", String.class, username);
			assertThat(stored).startsWith("{argon2}");
			assertThat(encoder.matches(password, stored.substring("{argon2}".length()))).isTrue();
		});
	}

	@Test
	void rejectsClienteWithoutCustomer() {
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id) VALUES (?, ?, ?, 'CLIENTE', NULL)",
				UUID.randomUUID().toString(), "orphan", "{argon2}x"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

}

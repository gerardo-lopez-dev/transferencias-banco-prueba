package py.bancoprueba.banking.authentication.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.authentication.application.usecases.FindUsernamesByCustomerIdsUseCase;
import py.bancoprueba.banking.support.LedgerFixtures;

/** The usernames of many customers in one call, against a real SQL Server. Only usernames come out. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class FindUsernamesByCustomerIdsInputPortTest {

	@Autowired
	private FindUsernamesByCustomerIdsUseCase usernames;

	@Autowired
	private JdbcTemplate jdbc;

	private UUID customerWithUser(String username) {
		UUID customer = new LedgerFixtures(jdbc).customer();
		jdbc.update(
				"INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id, active) VALUES (?, ?, 'x', 'CLIENTE', ?, 1)",
				UUID.randomUUID().toString(), username, customer.toString());
		return customer;
	}

	@Test
	void returnsTheUsernameOfEachCustomerThatHasOne() {
		UUID ana = customerWithUser("ana-test-" + UUID.randomUUID().toString().substring(0, 8));
		UUID withoutUser = new LedgerFixtures(jdbc).customer();

		Map<UUID, String> result = usernames.find(List.of(ana, withoutUser, UUID.randomUUID()));

		assertThat(result).containsOnlyKeys(ana);
		assertThat(result.get(ana)).startsWith("ana-test-");
	}

	@Test
	void theSeedCustomersMapToTheirUsers() {
		UUID ana = UUID.fromString("11111111-1111-1111-1111-111111111111");

		assertThat(usernames.find(List.of(ana))).containsEntry(ana, "cliente1");
	}

	@Test
	void anEmptyRequestIsAnEmptyAnswer() {
		assertThat(usernames.find(List.of())).isEmpty();
	}

}

package py.bancoprueba.banking.accounts.application.ports.input;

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
import py.bancoprueba.banking.accounts.application.usecases.FindMaskedAccountNumbersUseCase;
import py.bancoprueba.banking.support.LedgerFixtures;

/** The masked numbers of many accounts in one call, against a real SQL Server. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class FindMaskedAccountNumbersInputPortTest {

	@Autowired
	private FindMaskedAccountNumbersUseCase maskedNumbers;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void returnsOnlyTheMaskedNumberOfEachAccountWhoeverOwnsIt() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		String firstNumber = LedgerFixtures.randomNumber();
		String secondNumber = LedgerFixtures.randomNumber();
		UUID first = fixtures.account(fixtures.customer(), "PYG", firstNumber, "5", "ACTIVE");
		UUID second = fixtures.account(fixtures.customer(), "USD", secondNumber, "5.00", "INACTIVE");

		Map<UUID, String> result = maskedNumbers.find(List.of(first, second, UUID.randomUUID()));

		assertThat(result).containsOnly(Map.entry(first, "****" + firstNumber.substring(6)),
				Map.entry(second, "****" + secondNumber.substring(6)));
		assertThat(result.toString()).doesNotContain(firstNumber).doesNotContain(secondNumber);
	}

	@Test
	void anEmptyRequestIsAnEmptyAnswer() {
		assertThat(maskedNumbers.find(List.of())).isEmpty();
	}

}

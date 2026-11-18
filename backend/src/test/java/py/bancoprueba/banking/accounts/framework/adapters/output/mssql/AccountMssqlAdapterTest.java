package py.bancoprueba.banking.accounts.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Currency;

/** The SQL Server adapter against a real database, with the seed data. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AccountMssqlAdapterTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID CARLOS = UUID.fromString("22222222-2222-2222-2222-222222222222");

	@Autowired
	private AccountOutputPort accounts;

	@Test
	void findsOnlyTheCustomersAccountsOrdered() {
		List<Account> ana = accounts.findByCustomerId(ANA);
		assertThat(ana).extracting(a -> a.number().value()).containsExactly("1000001234", "1000005678");
		assertThat(ana).allMatch(a -> a.customerId().equals(ANA));

		assertThat(accounts.findByCustomerId(CARLOS)).extracting(a -> a.number().value())
			.containsExactly("2000004321", "2000009999", "2000008765");
	}

	@Test
	void balanceComesBackWithTheScaleOfItsCurrency() {
		List<Account> ana = accounts.findByCustomerId(ANA);
		assertThat(ana.get(0).balance().currency()).isEqualTo(Currency.PYG);
		assertThat(ana.get(0).balance().amount().toPlainString()).isEqualTo("15000000");
		assertThat(ana.get(1).balance().currency()).isEqualTo(Currency.USD);
		assertThat(ana.get(1).balance().amount().toPlainString()).isEqualTo("2500.00");
	}

	@Test
	void findsByIdWithItsStatus() {
		Account inactive = accounts.findById(UUID.fromString("cccccccc-0000-0000-0000-000000000005")).orElseThrow();
		assertThat(inactive.status()).isEqualTo(AccountStatus.INACTIVE);
		assertThat(inactive.customerId()).isEqualTo(CARLOS);
		assertThat(accounts.findById(UUID.randomUUID())).isEmpty();
	}

	@Test
	void unknownCustomerHasNoAccounts() {
		assertThat(accounts.findByCustomerId(UUID.randomUUID())).isEmpty();
	}

}

package py.bancoprueba.banking.accounts.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.application.ports.output.AccountAccessAuditPort;
import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/** Pure unit tests of both use cases against fake ports (no Spring). */
class CustomerAccountsInputPortsTest {

	private static final UUID ANA = UUID.randomUUID();

	private static final UUID CARLOS = UUID.randomUUID();

	private final Account anaUsd = account(ANA, "1000005678", Currency.USD, "2500.00");

	private final Account anaPyg = account(ANA, "1000001234", Currency.PYG, "15000000");

	private final Account anaPyg2 = account(ANA, "1000000001", Currency.PYG, "1");

	private final Account carlos = account(CARLOS, "2000004321", Currency.PYG, "8000000");

	private final FakeAccounts accounts = new FakeAccounts(List.of(anaUsd, anaPyg, anaPyg2, carlos));

	private final FakeAudit audit = new FakeAudit();

	private final ListCustomerAccountsInputPort list = new ListCustomerAccountsInputPort(accounts);

	private final GetCustomerAccountInputPort get = new GetCustomerAccountInputPort(accounts, audit);

	@Test
	void listsOnlyTheCustomersAccountsOrderedByCurrencyThenNumber() {
		assertThat(list.list(ANA)).containsExactly(anaPyg2, anaPyg, anaUsd);
	}

	@Test
	void customerWithoutAccountsGetsAnEmptyList() {
		assertThat(list.list(UUID.randomUUID())).isEmpty();
	}

	@Test
	void ownAccountIsReturnedWithoutAudit() {
		assertThat(get.get(ANA, anaPyg.id())).isEqualTo(anaPyg);
		assertThat(audit.events).isEmpty();
	}

	@Test
	void missingAccountIsNotFoundAndNotAudited() {
		assertThatThrownBy(() -> get.get(ANA, UUID.randomUUID())).isInstanceOf(AccountNotFoundException.class);
		assertThat(audit.events).isEmpty();
	}

	@Test
	void foreignAccountIsAuditedAndGivesTheSameException() {
		Throwable foreign = org.assertj.core.api.Assertions.catchThrowable(() -> get.get(ANA, carlos.id()));
		Throwable missing = org.assertj.core.api.Assertions.catchThrowable(() -> get.get(ANA, UUID.randomUUID()));

		assertThat(foreign).isInstanceOf(AccountNotFoundException.class);
		assertThat(foreign.getClass()).isEqualTo(missing.getClass());
		assertThat(foreign.getMessage()).isEqualTo(missing.getMessage());
		assertThat(audit.events).containsExactly(ANA + "->" + carlos.id());
	}

	private static Account account(UUID customer, String number, Currency currency, String balance) {
		return new Account(UUID.randomUUID(), customer, new AccountNumber(number),
				new Money(new BigDecimal(balance), currency), AccountStatus.ACTIVE);
	}

	private record FakeAccounts(List<Account> all) implements AccountOutputPort {

		@Override
		public List<Account> findByCustomerId(UUID customerId) {
			return all.stream().filter(a -> a.belongsTo(customerId)).toList();
		}

		@Override
		public Optional<Account> findById(UUID accountId) {
			return all.stream().filter(a -> a.id().equals(accountId)).findFirst();
		}

		@Override
		public List<Account> findAllById(java.util.Collection<UUID> accountIds) {
			return all.stream().filter(account -> accountIds.contains(account.id())).toList();
		}

		@Override
		public Optional<Account> findByNumber(AccountNumber number) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<Account> lockInOrder(List<UUID> idsInLockOrder) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void updateBalance(Account account) {
			throw new UnsupportedOperationException();
		}

	}

	private static final class FakeAudit implements AccountAccessAuditPort {

		private final List<String> events = new ArrayList<>();

		@Override
		public void foreignAccountAccess(UUID customerId, UUID accountId) {
			events.add(customerId + "->" + accountId);
		}

	}

}

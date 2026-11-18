package py.bancoprueba.banking.accounts.application.ports.input;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.ListCustomerAccountsUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;

/** Use case: list the accounts of a customer, in a stable order (currency, then number). */
@Service
@Transactional(readOnly = true)
public class ListCustomerAccountsInputPort implements ListCustomerAccountsUseCase {

	private static final Comparator<Account> BY_CURRENCY_THEN_NUMBER = Comparator
		.comparing((Account account) -> account.balance().currency())
		.thenComparing(account -> account.number().value());

	private final AccountOutputPort accounts;

	public ListCustomerAccountsInputPort(AccountOutputPort accounts) {
		this.accounts = accounts;
	}

	@Override
	public List<Account> list(UUID customerId) {
		return accounts.findByCustomerId(customerId).stream().sorted(BY_CURRENCY_THEN_NUMBER).toList();
	}

}

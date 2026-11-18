package py.bancoprueba.banking.accounts.application.usecases;

import java.util.List;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.Account;

/** Use case: list the accounts of a customer. */
public interface ListCustomerAccountsUseCase {

	/** The customer's accounts ordered by currency and then by number. */
	List<Account> list(UUID customerId);

}

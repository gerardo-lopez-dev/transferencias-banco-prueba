package py.bancoprueba.banking.accounts.application.usecases;

import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.Account;

/** Use case: get one account of a customer. */
public interface GetCustomerAccountUseCase {

	/**
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if the account does not exist
	 *         or belongs to another customer (the same exception for both)
	 */
	Account get(UUID customerId, UUID accountId);

}

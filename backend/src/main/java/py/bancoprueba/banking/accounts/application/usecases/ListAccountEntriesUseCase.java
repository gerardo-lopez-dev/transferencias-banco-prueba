package py.bancoprueba.banking.accounts.application.usecases;

import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.DateRange;
import py.bancoprueba.banking.accounts.domain.vo.EntryPage;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;

/** Use case: list the ledger entries of an account of a customer, most recent first. */
public interface ListAccountEntriesUseCase {

	/**
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if the account does not
	 *         exist or belongs to another customer (the same exception for both)
	 */
	EntryPage list(UUID customerId, UUID accountId, DateRange range, PageRequest pageRequest);

}

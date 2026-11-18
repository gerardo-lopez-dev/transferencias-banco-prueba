package py.bancoprueba.banking.accounts.application.ports.output;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;

/** Outbound port: account storage. */
public interface AccountOutputPort {

	List<Account> findByCustomerId(UUID customerId);

	Optional<Account> findById(UUID accountId);


	/** The accounts with those ids, whoever owns them (the ones that do not exist are left out). */
	List<Account> findAllById(Collection<UUID> accountIds);

	/** The account with that full number, whoever owns it. */
	Optional<Account> findByNumber(AccountNumber number);

	/**
	 * Locks the accounts one by one, in the order given, until the end of the current transaction (a row lock that
	 * blocks other writers and other lockers), and returns them with the balance read UNDER the lock, never a
	 * value cached before it. The caller must pass the same fixed order every time to avoid deadlocks.
	 *
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if one does not exist
	 */
	List<Account> lockInOrder(List<UUID> idsInLockOrder);

	/** Writes the balance of an account that this transaction has locked. Fails if the database rejects it (CHECK). */
	void updateBalance(Account account);

}

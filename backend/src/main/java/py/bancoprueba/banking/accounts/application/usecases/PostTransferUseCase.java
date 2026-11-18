package py.bancoprueba.banking.accounts.application.usecases;

import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PostingResult;

/**
 * Use case: move money between two accounts. This is the only way the balance of an account changes by a
 * transfer (ADR-029): the module that owns the balance and the ledger does the debit, the credit and the two
 * entries. It joins the transaction of the caller, so the posting and the caller's records commit or roll back together.
 */
public interface PostTransferUseCase {

	/**
	 * Locks both accounts (always in the same order, so two transfers never wait for each other in a cycle), reads
	 * their balances under the lock, debits the source, credits the destination and writes the two ledger entries.
	 *
	 * @param description what the customer wrote, or {@code null}; it is added to the description of both entries
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException if the source balance is
	 *         lower than the amount. Nothing is changed, and the caller's transaction is NOT marked for rollback,
	 *         so the caller can record the rejection and commit.
	 * @throws py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException if the amount, the source
	 *         and the destination do not share the currency (same: nothing changed, no rollback mark)
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if an account does not exist
	 */
	PostingResult post(UUID sourceId, UUID destinationId, Money amount, UUID transferId, String description);

}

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
	 * @param debit what leaves the source, in the currency of the source account
	 * @param credit what arrives at the destination, in the currency of the destination account. It equals {@code debit}
	 *        for a same-currency transfer; for a cross-currency one the caller has already converted it (this module
	 *        knows nothing about exchange rates). Each ledger entry carries the amount in the currency of its account.
	 * @param description what the customer wrote, or {@code null}; it is added to the description of both entries
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException if the source balance is
	 *         lower than the debit. Nothing is changed, and the caller's transaction is NOT marked for rollback,
	 *         so the caller can record the rejection and commit.
	 * @throws py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException if the debit does not
	 *         match the currency of the source, or the credit that of the destination (same: nothing changed, no rollback mark)
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if an account does not exist
	 */
	PostingResult post(UUID sourceId, UUID destinationId, Money debit, Money credit, UUID transferId,
			String description);

	/**
	 * Returns the money of an earlier transfer with two NEW entries (counter-entries): a {@code DEBIT} on the original
	 * destination and a {@code CREDIT} on the original source, for the amounts of the original transfer and the same {@code transferId}
	 * (D5, RFC-006). The old entries are not touched. Same locks, same order and same re-read under the lock as
	 * {@link #post}. {@code debited} is what the original source paid and {@code credited} what the original destination
	 * received: the destination gives back {@code credited} and the source gets back {@code debited}. No rate is read.
	 * An inactive account does not stop it: it is a correction by the bank.
	 *
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException if the original destination
	 *         no longer has {@code credited}. Nothing is changed.
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if an account does not exist
	 */
	PostingResult postReversal(UUID originalSourceId, UUID originalDestinationId, Money debited, Money credited,
			UUID transferId);

}

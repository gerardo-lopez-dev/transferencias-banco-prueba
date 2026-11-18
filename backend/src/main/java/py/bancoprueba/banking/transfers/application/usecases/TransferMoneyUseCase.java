package py.bancoprueba.banking.transfers.application.usecases;

/** Use case: transfer money from an account of the customer to any account, safe to retry (idempotent). */
public interface TransferMoneyUseCase {

	/**
	 * Runs the whole transfer in one transaction (or answers a repetition of an earlier request without touching
	 * any balance). A business rejection is not an exception: it is a recorded {@code RECHAZADA} transfer.
	 *
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if the source account does
	 *         not exist or belongs to another customer (audited, nothing is recorded)
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException if the amount is zero, negative,
	 *         not a number or has more decimals than the currency of the source (nothing is recorded)
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InvalidAccountNumberException if the destination
	 *         number is not 8 to 20 digits (nothing is recorded)
	 */
	TransferResult transfer(TransferCommand command);

}

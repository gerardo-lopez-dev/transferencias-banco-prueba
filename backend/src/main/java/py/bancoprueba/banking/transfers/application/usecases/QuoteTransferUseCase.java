package py.bancoprueba.banking.transfers.application.usecases;

/** Use case: price a transfer without executing it. Read only: nothing is recorded and no money moves. */
public interface QuoteTransferUseCase {

	/**
	 * A business rejection is not an exception: it is a {@link QuoteResult.Refused}.
	 *
	 * @throws py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException if the source account does
	 *         not exist or belongs to another customer (audited)
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException if the amount is zero, negative,
	 *         not a number or has more decimals than the currency of the source
	 * @throws py.bancoprueba.banking.accounts.domain.exception.InvalidAccountNumberException if the destination
	 *         number is not 8 to 20 digits
	 */
	QuoteResult quote(QuoteTransferCommand command);

}

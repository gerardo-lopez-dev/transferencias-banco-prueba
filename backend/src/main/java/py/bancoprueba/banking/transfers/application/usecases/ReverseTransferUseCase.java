package py.bancoprueba.banking.transfers.application.usecases;

/** Use case: an operator reverses a completed transfer of the last 24 hours, with counter-entries. */
public interface ReverseTransferUseCase {

	/**
	 * Everything in one transaction: state, balances, two counter-entries, daily usage and audit. A refusal changes
	 * nothing and is audited ({@code REVERSAL_REJECTED}).
	 *
	 * @return the transfer, now {@code REVERSADA}
	 * @throws py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException if it does not exist
	 * @throws py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException if it already is
	 * @throws py.bancoprueba.banking.transfers.domain.exception.TransferNotReversibleException if it is not {@code COMPLETADA}
	 * @throws py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException if more than 24 h passed
	 * @throws py.bancoprueba.banking.transfers.domain.exception.ReversalInsufficientFundsException if the destination
	 *         cannot return the money
	 */
	TransferDetails reverse(ReverseTransferCommand command);

}

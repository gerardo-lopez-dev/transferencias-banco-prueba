package py.bancoprueba.banking.transfers.domain.exception;

/** The destination account no longer has the money to return: the reversal is rejected and nothing changes. */
public class ReversalInsufficientFundsException extends RuntimeException {

	public ReversalInsufficientFundsException() {
		super("The destination account does not have the money to return", null, false, false);
	}

}

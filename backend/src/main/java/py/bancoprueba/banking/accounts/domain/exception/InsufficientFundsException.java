package py.bancoprueba.banking.accounts.domain.exception;

/** The balance of the account is lower than the amount to debit. Nothing was changed when it is thrown. */
public class InsufficientFundsException extends RuntimeException {

	public InsufficientFundsException() {
		super("Insufficient funds", null, false, false);
	}

}

package py.bancoprueba.banking.accounts.domain.exception;

/** Two amounts, or an amount and an account, do not share the currency. */
public class CurrencyMismatchException extends RuntimeException {

	public CurrencyMismatchException(String message) {
		super(message, null, false, false);
	}

}

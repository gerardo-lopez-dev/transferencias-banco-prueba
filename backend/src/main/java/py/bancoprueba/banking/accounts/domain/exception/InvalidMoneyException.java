package py.bancoprueba.banking.accounts.domain.exception;

/** The amount is negative or has more decimals than its currency allows. */
public class InvalidMoneyException extends RuntimeException {

	public InvalidMoneyException(String message) {
		super(message);
	}

}

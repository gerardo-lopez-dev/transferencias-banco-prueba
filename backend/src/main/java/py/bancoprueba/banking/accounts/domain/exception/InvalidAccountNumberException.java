package py.bancoprueba.banking.accounts.domain.exception;

/** The account number is not 8 to 20 digits. The value is not in the message: it could be a real number. */
public class InvalidAccountNumberException extends RuntimeException {

	public InvalidAccountNumberException() {
		super("Invalid account number");
	}

}

package py.bancoprueba.banking.accounts.domain.exception;

/**
 * The account does not exist or is not the customer's. Deliberately the same exception for both, so the
 * client cannot tell them apart (ADR-008).
 */
public class AccountNotFoundException extends RuntimeException {

	public AccountNotFoundException() {
		super("Account not found", null, false, false);
	}

}

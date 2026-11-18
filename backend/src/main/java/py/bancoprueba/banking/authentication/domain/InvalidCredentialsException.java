package py.bancoprueba.banking.authentication.domain;

/**
 * Login failed. Deliberately generic: unknown user, wrong password and inactive user are indistinguishable.
 */
public class InvalidCredentialsException extends RuntimeException {

	public InvalidCredentialsException() {
		super("Invalid credentials", null, false, false);
	}

}

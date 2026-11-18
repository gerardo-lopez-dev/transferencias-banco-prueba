package py.bancoprueba.banking.claims.domain.exception;

/** The text of a claim is missing or outside the allowed length. */
public class InvalidClaimTextException extends RuntimeException {

	public InvalidClaimTextException(String message) {
		super(message, null, false, false);
	}

}

package py.bancoprueba.banking.claims.domain.exception;

/** A classification breaks the schema of RF9 (missing category or priority, summary empty or over 200 characters). */
public class InvalidClaimClassificationException extends ClassificationFailedException {

	public InvalidClaimClassificationException(String message) {
		super(message);
	}

}

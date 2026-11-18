package py.bancoprueba.banking.claims.domain.exception;

/**
 * A classifier could not produce a classification (timeout, provider error, refusal, invalid answer). The use case
 * answers with the rule-based fallback. The message never carries the claim text.
 */
public class ClassificationFailedException extends RuntimeException {

	public ClassificationFailedException(String message) {
		super(message, null, false, false);
	}

	public ClassificationFailedException(String message, Throwable cause) {
		super(message, cause, false, false);
	}

}

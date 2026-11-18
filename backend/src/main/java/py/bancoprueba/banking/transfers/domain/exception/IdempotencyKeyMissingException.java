package py.bancoprueba.banking.transfers.domain.exception;

/** The request came without the {@code Idempotency-Key} header. */
public class IdempotencyKeyMissingException extends RuntimeException {

	public IdempotencyKeyMissingException() {
		super("The Idempotency-Key header is required", null, false, false);
	}

}

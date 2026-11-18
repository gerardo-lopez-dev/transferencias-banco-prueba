package py.bancoprueba.banking.transfers.domain.exception;

/** The idempotency key is not a UUID. */
public class InvalidIdempotencyKeyException extends RuntimeException {

	public InvalidIdempotencyKeyException() {
		super("The idempotency key must be a UUID", null, false, false);
	}

}

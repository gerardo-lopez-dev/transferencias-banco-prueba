package py.bancoprueba.banking.transfers.application.ports.input;

/**
 * Internal signal between {@link TransferExecution} and {@link LedgerSentinel}: another request with the same key
 * committed first. Being unchecked, it makes Spring roll back the transaction of the duplicate (which already
 * inserted its own {@code PENDIENTE} transfer); {@code LedgerSentinel} catches it afterwards and re-reads the key.
 */
class DuplicateIdempotencyKeyException extends RuntimeException {

	private final TransferExecution.Request request;

	DuplicateIdempotencyKeyException(TransferExecution.Request request) {
		super("Idempotency key already used by a concurrent request", null, false, false);
		this.request = request;
	}

	TransferExecution.Request request() {
		return request;
	}

}

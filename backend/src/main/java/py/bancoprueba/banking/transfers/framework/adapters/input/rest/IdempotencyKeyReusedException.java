package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

/** The controller's way to answer a reused idempotency key (422): the advice turns it into problem+json. */
class IdempotencyKeyReusedException extends RuntimeException {

	IdempotencyKeyReusedException() {
		super("Idempotency key reused with another body", null, false, false);
	}

}

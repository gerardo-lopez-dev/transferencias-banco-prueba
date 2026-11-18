package py.bancoprueba.banking.transfers.domain.exception;

/** The transfer does not exist, or it belongs to another customer: the same answer for both (ADR-008). */
public class TransferNotFoundException extends RuntimeException {

	public TransferNotFoundException() {
		super("Transfer not found", null, false, false);
	}

}

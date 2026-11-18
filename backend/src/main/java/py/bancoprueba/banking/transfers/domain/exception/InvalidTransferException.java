package py.bancoprueba.banking.transfers.domain.exception;

/** The data of a transfer breaks one of its rules (for example, a reason on a transfer that is not rejected). */
public class InvalidTransferException extends RuntimeException {

	public InvalidTransferException(String message) {
		super(message, null, false, false);
	}

}

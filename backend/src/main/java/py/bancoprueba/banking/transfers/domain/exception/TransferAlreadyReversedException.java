package py.bancoprueba.banking.transfers.domain.exception;

/** The transfer is already {@code REVERSADA}: a second reversal moves no money (idempotent by state). */
public class TransferAlreadyReversedException extends RuntimeException {

	public TransferAlreadyReversedException() {
		super("The transfer was already reversed", null, false, false);
	}

}

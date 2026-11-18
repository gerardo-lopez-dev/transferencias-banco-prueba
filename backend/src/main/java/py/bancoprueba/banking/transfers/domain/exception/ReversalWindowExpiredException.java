package py.bancoprueba.banking.transfers.domain.exception;

/** More than the reversal window (24 h) has passed since the transfer was completed. */
public class ReversalWindowExpiredException extends RuntimeException {

	public ReversalWindowExpiredException() {
		super("More time than the reversal window has passed since the transfer was completed", null, false, false);
	}

}

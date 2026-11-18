package py.bancoprueba.banking.accounts.domain.exception;

/** The page number or the page size is out of range. */
public class InvalidPageRequestException extends RuntimeException {

	private final String field;

	public InvalidPageRequestException(String field, String message) {
		super(message);
		this.field = field;
	}

	/** Name of the offending parameter ({@code page} or {@code size}). */
	public String field() {
		return field;
	}

}

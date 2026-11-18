package py.bancoprueba.banking.accounts.domain.exception;

/** The start of a date range is after its end. */
public class InvalidDateRangeException extends RuntimeException {

	public InvalidDateRangeException() {
		super("The start date is after the end date");
	}

}

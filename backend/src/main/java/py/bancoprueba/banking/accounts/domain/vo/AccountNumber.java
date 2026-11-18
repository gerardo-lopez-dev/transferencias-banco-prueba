package py.bancoprueba.banking.accounts.domain.vo;

import java.util.Objects;

import py.bancoprueba.banking.accounts.domain.exception.InvalidAccountNumberException;

/**
 * Account number: 8 to 20 digits. It is shown only masked, and {@link #toString()} is masked too, so
 * an accidental log never prints the full number (CONSTITUTION §II.4).
 */
public record AccountNumber(String value) {

	private static final int MIN_LENGTH = 8;

	private static final int MAX_LENGTH = 20;

	private static final int VISIBLE_DIGITS = 4;

	public AccountNumber {
		Objects.requireNonNull(value, "value");
		if (value.length() < MIN_LENGTH || value.length() > MAX_LENGTH || !value.chars().allMatch(c -> c >= '0' && c <= '9')) {
			throw new InvalidAccountNumberException();
		}
	}

	/** {@code ****1234}: the last 4 digits. */
	public String masked() {
		return "****" + value.substring(value.length() - VISIBLE_DIGITS);
	}

	@Override
	public String toString() {
		return masked();
	}

}

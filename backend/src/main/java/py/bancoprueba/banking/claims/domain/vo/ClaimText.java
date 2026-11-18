package py.bancoprueba.banking.claims.domain.vo;

import py.bancoprueba.banking.claims.domain.exception.InvalidClaimTextException;

/**
 * The original text of a claim, as the customer wrote it (10 to 2000 characters once trimmed). It may hold personal
 * data, so {@code toString} hides it and it only goes to the {@link SensitiveDataMasker}: no classifier receives it.
 */
public record ClaimText(String value) {

	public static final int MIN_LENGTH = 10;

	public static final int MAX_LENGTH = 2000;

	public ClaimText {
		if (value == null) {
			throw new InvalidClaimTextException("The claim text is required.");
		}
		value = value.strip();
		if (value.length() < MIN_LENGTH || value.length() > MAX_LENGTH) {
			throw new InvalidClaimTextException(
					"The claim text must have between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters.");
		}
	}

	@Override
	public String toString() {
		return "ClaimText[length=" + value.length() + "]";
	}

}

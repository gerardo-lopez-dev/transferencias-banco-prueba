package py.bancoprueba.banking.claims.domain.vo;

import java.util.Objects;

/**
 * A claim text whose sensitive data was replaced by markers. The constructor is package-private: only the
 * {@link SensitiveDataMasker} builds one, so a classifier can never be handed the original text (the compiler
 * enforces RF9 (a)). {@code toString} hides the text.
 */
public final class MaskedClaimText {

	private final String value;

	MaskedClaimText(String value) {
		this.value = Objects.requireNonNull(value, "value");
	}

	public String value() {
		return value;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof MaskedClaimText that && value.equals(that.value);
	}

	@Override
	public int hashCode() {
		return value.hashCode();
	}

	@Override
	public String toString() {
		return "MaskedClaimText[length=" + value.length() + "]";
	}

}

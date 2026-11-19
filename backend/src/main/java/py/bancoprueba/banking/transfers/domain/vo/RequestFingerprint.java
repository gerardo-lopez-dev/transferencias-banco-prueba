package py.bancoprueba.banking.transfers.domain.vo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * SHA-256 (hex) of the canonical body of a transfer request (D5). It tells a repetition of a request from the
 * reuse of the same idempotency key with another body. "Canonical" means: the fields in a fixed order, the amount
 * already normalized to the scale of its currency (so {@code 1500000} and {@code 1500000.00} in PYG give the same
 * value) and an absent description equal to an empty one.
 */
public record RequestFingerprint(String value) {

	/** Exactly 64 lowercase hex characters: the 32 bytes of a SHA-256, as {@link HexFormat} writes them. */
	private static final Pattern HEX_64 = Pattern.compile("^[0-9a-f]{64}$");

	private static final String SEPARATOR = "|";

	public RequestFingerprint {
		Objects.requireNonNull(value, "value");
		if (!HEX_64.matcher(value).matches()) {
			throw new IllegalArgumentException("A fingerprint is 64 lowercase hex characters");
		}
	}

	/**
	 * @param amount the amount already parsed with the currency of the source account: {@link Money} fixes the scale
	 */
	public static RequestFingerprint of(UUID sourceAccountId, String destinationAccountNumber, Money amount,
			String description) {
		Objects.requireNonNull(sourceAccountId, "sourceAccountId");
		Objects.requireNonNull(destinationAccountNumber, "destinationAccountNumber");
		Objects.requireNonNull(amount, "amount");
		String canonical = String.join(SEPARATOR, sourceAccountId.toString(), destinationAccountNumber,
				amount.amount().toPlainString(), description == null ? "" : description);
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
			return new RequestFingerprint(HexFormat.of().formatHex(hash));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is always available in the JVM", e);
		}
	}

}

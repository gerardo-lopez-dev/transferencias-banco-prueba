package py.bancoprueba.banking.transfers.domain.vo;

import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.exception.InvalidIdempotencyKeyException;

/**
 * The key a client sends to make a transfer safe to retry. It is unique per customer. It is never logged:
 * {@link #toString()} hides it.
 */
public record IdempotencyKey(UUID value) {

	public IdempotencyKey {
		Objects.requireNonNull(value, "value");
	}

	/** @throws InvalidIdempotencyKeyException if the text is not a UUID */
	public static IdempotencyKey parse(String text) {
		Objects.requireNonNull(text, "text");
		try {
			return new IdempotencyKey(UUID.fromString(text.strip()));
		}
		catch (IllegalArgumentException e) {
			throw new InvalidIdempotencyKeyException();
		}
	}

	@Override
	public String toString() {
		return "IdempotencyKey[****]";
	}

}

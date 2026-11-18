package py.bancoprueba.banking.transfers.domain.vo;

import java.time.Duration;
import java.util.Objects;

import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferException;

/**
 * How the outbox relay works: how many events it takes per batch, how many times it tries an event, and how long it
 * waits after a failure (it doubles with each failure, up to {@link #MAX_BACKOFF}).
 */
public record RelayPolicy(int batchSize, int maxAttempts, Duration baseBackoff) {

	public static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

	public RelayPolicy {
		Objects.requireNonNull(baseBackoff, "baseBackoff");
		if (batchSize < 1) {
			throw new InvalidTransferException("The outbox batch size must be at least 1");
		}
		if (maxAttempts < 1) {
			throw new InvalidTransferException("The outbox max attempts must be at least 1");
		}
		if (baseBackoff.isZero() || baseBackoff.isNegative()) {
			throw new InvalidTransferException("The outbox base backoff must be positive");
		}
	}

	/** The wait after a failure, given the attempts made BEFORE it: base, 2 x base, 4 x base... never above 5 minutes. */
	public Duration backoff(int attemptsBefore) {
		// Past 20 doublings the cap has been reached long ago; the guard only avoids an overflow.
		Duration wait = baseBackoff.multipliedBy(1L << Math.min(attemptsBefore, 20));
		return wait.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : wait;
	}

}

package py.bancoprueba.banking.authentication.domain.vo;

import java.time.Duration;
import java.util.Objects;

/**
 * How long an account waits after consecutive failed logins (NIST SP 800-63B-4 section 3.2.2): the first
 * {@code freeAttempts} failures cost nothing; from the next one the wait is {@code baseDelay}, then it doubles with
 * each failure, up to {@code maxDelay}.
 */
public record LoginThrottlePolicy(int freeAttempts, Duration baseDelay, Duration maxDelay) {

	public LoginThrottlePolicy {
		Objects.requireNonNull(baseDelay, "baseDelay");
		Objects.requireNonNull(maxDelay, "maxDelay");
		if (freeAttempts < 0) {
			throw new IllegalArgumentException("The free login attempts must not be negative");
		}
		if (baseDelay.isZero() || baseDelay.isNegative()) {
			throw new IllegalArgumentException("The login base delay must be positive");
		}
		if (maxDelay.compareTo(baseDelay) < 0) {
			throw new IllegalArgumentException("The login max delay must not be shorter than the base delay");
		}
	}

	/** The wait after this many consecutive failures: zero while they are free, then base, 2 x base... never above the max. */
	public Duration delayAfter(int consecutiveFailures) {
		if (consecutiveFailures <= freeAttempts) {
			return Duration.ZERO;
		}
		// Doubling stops at the cap, so a huge counter neither overflows nor loops for long.
		Duration wait = baseDelay;
		for (long doublings = (long) consecutiveFailures - freeAttempts - 1; doublings > 0
				&& wait.compareTo(maxDelay) < 0; doublings--) {
			wait = wait.multipliedBy(2);
		}
		return wait.compareTo(maxDelay) > 0 ? maxDelay : wait;
	}

}

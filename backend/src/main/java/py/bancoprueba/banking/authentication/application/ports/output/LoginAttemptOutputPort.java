package py.bancoprueba.banking.authentication.application.ports.output;

import java.time.Instant;
import java.util.UUID;

/** Outbound port: the failed-login counter of a user and the wait it causes. */
public interface LoginAttemptOutputPort {

	/**
	 * Counts one more failed login and, when the policy asks for a wait, extends the wait (the longest one wins).
	 * It commits on its own: the failure stays even if the login transaction rolls back.
	 */
	void recordFailure(UUID userId, Instant now);

	/** Back to zero failures and no wait, in the caller's transaction. */
	void reset(UUID userId);

}

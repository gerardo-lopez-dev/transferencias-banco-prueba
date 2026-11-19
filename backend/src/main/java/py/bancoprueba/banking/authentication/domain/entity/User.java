package py.bancoprueba.banking.authentication.domain.entity;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.authentication.domain.vo.Role;

/**
 * Application user.
 *
 * @param customerId   only for {@link Role#CLIENTE}; {@code null} for operators
 * @param failedLogins consecutive failed logins since the last success
 * @param lockedUntil  end of the wait after repeated failures; {@code null} when there is none
 */
public record User(UUID id, String username, String passwordHash, Role role, UUID customerId, boolean active,
		int failedLogins, Instant lockedUntil) {

	/** Whether the account is still waiting at that moment (the wait ends exactly at {@code lockedUntil}). */
	public boolean isThrottledAt(Instant now) {
		return lockedUntil != null && lockedUntil.isAfter(now);
	}

	/** Never prints the hash. */
	@Override
	public String toString() {
		return "User[id=" + id + ", username=" + username + ", role=" + role + ", active=" + active + "]";
	}

}

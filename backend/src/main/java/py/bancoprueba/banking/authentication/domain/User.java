package py.bancoprueba.banking.authentication.domain;

import java.util.UUID;

/**
 * Application user.
 *
 * @param customerId only for {@link Role#CLIENTE}; {@code null} for operators
 */
public record User(UUID id, String username, String passwordHash, Role role, UUID customerId, boolean active) {

	/** Never prints the hash. */
	@Override
	public String toString() {
		return "User[id=" + id + ", username=" + username + ", role=" + role + ", active=" + active + "]";
	}

}

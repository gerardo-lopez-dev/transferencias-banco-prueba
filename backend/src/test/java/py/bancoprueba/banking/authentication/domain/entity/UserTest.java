package py.bancoprueba.banking.authentication.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.authentication.domain.vo.Role;

class UserTest {

	private static final Instant NOW = Instant.parse("2026-11-19T12:00:00Z");

	private static User userLockedUntil(Instant lockedUntil) {
		return new User(UUID.randomUUID(), "cliente1", "hash", Role.CLIENTE, UUID.randomUUID(), true, 6, lockedUntil);
	}

	@Test
	void withoutWaitItIsNotThrottled() {
		assertThat(userLockedUntil(null).isThrottledAt(NOW)).isFalse();
	}

	@Test
	void whileTheWaitLastsItIsThrottled() {
		assertThat(userLockedUntil(NOW.plusSeconds(1)).isThrottledAt(NOW)).isTrue();
	}

	@Test
	void whenTheWaitEndsItIsNotThrottled() {
		assertThat(userLockedUntil(NOW).isThrottledAt(NOW)).isFalse();
		assertThat(userLockedUntil(NOW.minusSeconds(30)).isThrottledAt(NOW)).isFalse();
	}

}

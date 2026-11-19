package py.bancoprueba.banking.authentication.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The wait after consecutive failed logins, in plain Java. */
class LoginThrottlePolicyTest {

	private final LoginThrottlePolicy policy = new LoginThrottlePolicy(5, Duration.ofSeconds(30), Duration.ofHours(1));

	@ParameterizedTest
	@CsvSource({ "0", "1", "4", "5" })
	void freeAttemptsCostNothing(int failures) {
		assertThat(policy.delayAfter(failures)).isEqualTo(Duration.ZERO);
	}

	@ParameterizedTest
	@CsvSource({ "6,PT30S", "7,PT1M", "8,PT2M", "9,PT4M", "10,PT8M", "11,PT16M", "12,PT32M" })
	void waitDoublesWithEachFailure(int failures, Duration expected) {
		assertThat(policy.delayAfter(failures)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource({ "13", "20", "1000", "2147483647" })
	void waitNeverExceedsTheCeilingAndDoesNotOverflow(int failures) {
		assertThat(policy.delayAfter(failures)).isEqualTo(Duration.ofHours(1));
	}

	@Test
	void zeroFreeAttemptsWaitsFromTheFirstFailure() {
		assertThat(new LoginThrottlePolicy(0, Duration.ofSeconds(1), Duration.ofSeconds(8)).delayAfter(1))
			.isEqualTo(Duration.ofSeconds(1));
	}

	@Test
	void invalidSettingsAreRejected() {
		assertThatThrownBy(() -> new LoginThrottlePolicy(-1, Duration.ofSeconds(30), Duration.ofHours(1)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LoginThrottlePolicy(5, Duration.ZERO, Duration.ofHours(1)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LoginThrottlePolicy(5, Duration.ofSeconds(-3), Duration.ofHours(1)))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new LoginThrottlePolicy(5, Duration.ofMinutes(2), Duration.ofMinutes(1)))
			.isInstanceOf(IllegalArgumentException.class);
	}

}

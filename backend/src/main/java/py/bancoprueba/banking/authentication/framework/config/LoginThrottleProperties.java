package py.bancoprueba.banking.authentication.framework.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import py.bancoprueba.banking.authentication.domain.vo.LoginThrottlePolicy;

/**
 * Typed settings of the login throttle (J4), validated at startup. The defaults live in {@code application.yml}.
 *
 * @param freeAttempts consecutive failures that cost no wait
 * @param baseDelay    wait after the first failure past the free ones; it doubles on each one
 * @param maxDelay     ceiling of the wait
 */
@Validated
@ConfigurationProperties("banking.authentication.login-throttle")
public record LoginThrottleProperties(int freeAttempts, @NotNull Duration baseDelay, @NotNull Duration maxDelay) {

	/** The domain policy. Negative values or a max below the base fail here, at startup. */
	public LoginThrottlePolicy toPolicy() {
		return new LoginThrottlePolicy(freeAttempts, baseDelay, maxDelay);
	}

}

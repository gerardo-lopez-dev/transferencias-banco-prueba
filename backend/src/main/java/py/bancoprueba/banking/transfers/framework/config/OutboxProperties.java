package py.bancoprueba.banking.transfers.framework.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;

/**
 * Typed settings of the outbox relay (J4), validated at startup. The defaults live in {@code application.yml}.
 *
 * @param enabled      whether the scheduler runs (tests turn it off and call the relay by hand)
 * @param pollInterval wait between two runs of the relay
 * @param batchSize    events taken per run
 * @param maxAttempts  attempts before an event is left as FAILED
 * @param baseBackoff  wait after the first failure; it doubles on each one, with a ceiling of 5 minutes
 */
@Validated
@ConfigurationProperties("banking.outbox")
public record OutboxProperties(boolean enabled, @NotNull Duration pollInterval, @Min(1) int batchSize,
		@Min(1) int maxAttempts, @NotNull Duration baseBackoff) {

	/** The domain policy. A zero or negative backoff fails here, at startup. */
	public RelayPolicy toRelayPolicy() {
		return new RelayPolicy(batchSize, maxAttempts, baseBackoff);
	}

}

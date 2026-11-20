package py.bancoprueba.banking.transfers.application.ports.output;

import java.time.Instant;
import java.util.Optional;

import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;

/** Outbound port: the bank's PYG per USD rates (D1). */
public interface ExchangeRateOutputPort {

	/**
	 * The rate in force at {@code now}: the most recent one whose {@code validFrom} is not after it (inclusive). A
	 * rate has no expiry, it rules until the next one is loaded. Empty when no rate has started yet.
	 */
	Optional<ExchangeRate> currentAt(Instant now);

}

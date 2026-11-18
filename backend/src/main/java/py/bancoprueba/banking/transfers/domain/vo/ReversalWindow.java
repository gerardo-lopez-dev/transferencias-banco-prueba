package py.bancoprueba.banking.transfers.domain.vo;

import java.time.Duration;
import java.util.Objects;

/**
 * How long after its completion a transfer can still be reversed (assumption 6: 24 hours). The same window limits the
 * list of recent transfers the operator sees.
 */
public record ReversalWindow(Duration value) {

	public ReversalWindow {
		Objects.requireNonNull(value, "value");
		if (!value.isPositive()) {
			throw new IllegalArgumentException("The reversal window must be greater than zero");
		}
	}

}

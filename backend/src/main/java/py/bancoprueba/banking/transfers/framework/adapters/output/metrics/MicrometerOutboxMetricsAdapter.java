package py.bancoprueba.banking.transfers.framework.adapters.output.metrics;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxMetricsOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;

/**
 * Micrometer implementation of {@link OutboxMetricsOutputPort} (RA4):
 * <ul>
 * <li>{@code banking.outbox.published}: events delivered;</li>
 * <li>{@code banking.outbox.failed}: events that ran out of attempts (dead letters);</li>
 * <li>{@code banking.outbox.pending}: a gauge that asks the table how many events are waiting, each time it is read.</li>
 * </ul>
 */
@Component
class MicrometerOutboxMetricsAdapter implements OutboxMetricsOutputPort {

	static final String PUBLISHED = "banking.outbox.published";

	static final String FAILED = "banking.outbox.failed";

	static final String PENDING = "banking.outbox.pending";

	private final Counter published;

	private final Counter failed;

	MicrometerOutboxMetricsAdapter(MeterRegistry registry, OutboxOutputPort outbox) {
		this.published = Counter.builder(PUBLISHED).description("Outbox events delivered").register(registry);
		this.failed = Counter.builder(FAILED)
			.description("Outbox events that ran out of attempts (dead letter)")
			.register(registry);
		Gauge.builder(PENDING, outbox, OutboxOutputPort::countPending)
			.description("Outbox events waiting to be published")
			.strongReference(true)
			.register(registry);
	}

	@Override
	public void published() {
		published.increment();
	}

	@Override
	public void failed() {
		failed.increment();
	}

}

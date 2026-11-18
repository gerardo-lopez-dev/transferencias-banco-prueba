package py.bancoprueba.banking.transfers.framework.adapters.output.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;

/** RA4: the two counters and the gauge of the outbox, with a simple registry and a fake table. */
class MicrometerOutboxMetricsAdapterTest {

	private final AtomicLong pending = new AtomicLong(3);

	private final OutboxOutputPort table = new OutboxOutputPort() {
		@Override
		public void append(OutboxEvent event) {
		}

		@Override
		public List<OutboxEvent> lockDue(Instant now, int batchSize) {
			return List.of();
		}

		@Override
		public void update(OutboxEvent event) {
		}

		@Override
		public long countPending() {
			return pending.get();
		}
	};

	private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

	private final MicrometerOutboxMetricsAdapter metrics = new MicrometerOutboxMetricsAdapter(registry, table);

	@Test
	void publishedAndFailedAreCounted() {
		metrics.published();
		metrics.published();
		metrics.failed();

		assertThat(registry.get("banking.outbox.published").counter().count()).isEqualTo(2.0);
		assertThat(registry.get("banking.outbox.failed").counter().count()).isEqualTo(1.0);
	}

	@Test
	void thePendingGaugeAsksTheTableEachTimeItIsRead() {
		assertThat(registry.get("banking.outbox.pending").gauge().value()).isEqualTo(3.0);

		pending.set(0);

		assertThat(registry.get("banking.outbox.pending").gauge().value()).isZero();
	}

}

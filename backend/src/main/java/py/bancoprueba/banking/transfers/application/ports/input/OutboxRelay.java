package py.bancoprueba.banking.transfers.application.ports.input;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.transfers.application.ports.output.OutboxMetricsOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferEventPublisher;
import py.bancoprueba.banking.transfers.application.usecases.RelayOutboxUseCase;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;
import py.bancoprueba.banking.transfers.domain.vo.OutboxStatus;
import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;

/**
 * Polling publisher of the transactional outbox (ADR-026, D3). One batch = one transaction: the due {@code PENDING}
 * events are locked (a second relay skips them), each is published, and its new state is saved. A failure of one
 * event does not stop the others: it gets one more attempt and a longer wait, and after the last attempt it is left
 * as {@code FAILED}. Delivery is at-least-once: if the application dies after the consumer committed and before this
 * transaction does, the event is published again, and the consumer ignores the repetition.
 */
@Service
public class OutboxRelay implements RelayOutboxUseCase {

	private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

	private final OutboxOutputPort outbox;

	private final TransferEventPublisher publisher;

	private final OutboxMetricsOutputPort metrics;

	private final RelayPolicy policy;

	private final Clock clock;

	public OutboxRelay(OutboxOutputPort outbox, TransferEventPublisher publisher, OutboxMetricsOutputPort metrics,
			RelayPolicy policy, Clock clock) {
		this.outbox = outbox;
		this.publisher = publisher;
		this.metrics = metrics;
		this.policy = policy;
		this.clock = clock;
	}

	@Override
	@Transactional
	public int runOnce() {
		Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
		List<OutboxEvent> batch = outbox.lockDue(now, policy.batchSize());
		for (OutboxEvent event : batch) {
			try {
				publisher.publish(event.message());
			}
			catch (RuntimeException e) {
				OutboxEvent failed = event.failedAttempt(now, errorType(e), policy);
				outbox.update(failed);
				if (failed.status() == OutboxStatus.FAILED) {
					metrics.failed();
				}
				// Only the type of the exception: its message could carry data.
				log.warn("outbox event {} not published (attempt {}, {})", event.id(), failed.attempts(),
						failed.lastError());
				continue;
			}
			outbox.update(event.published(now));
			metrics.published();
		}
		return batch.size();
	}

	private static String errorType(RuntimeException e) {
		String name = e.getClass().getSimpleName();
		return name.isBlank() ? e.getClass().getName() : name;
	}

}

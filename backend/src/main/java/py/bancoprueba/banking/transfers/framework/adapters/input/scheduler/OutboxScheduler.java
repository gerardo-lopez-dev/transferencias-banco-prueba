package py.bancoprueba.banking.transfers.framework.adapters.input.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.transfers.application.usecases.RelayOutboxUseCase;

/**
 * Wakes the relay every {@code banking.outbox.poll-interval} (it waits for one run to finish before it counts the
 * next interval). It exists only when {@code banking.outbox.enabled=true}: the tests turn it off and call
 * {@code runOnce()} themselves.
 */
@Component
@ConditionalOnProperty(name = "banking.outbox.enabled", havingValue = "true")
class OutboxScheduler {

	private final RelayOutboxUseCase relay;

	OutboxScheduler(RelayOutboxUseCase relay) {
		this.relay = relay;
	}

	@Scheduled(fixedDelayString = "${banking.outbox.poll-interval}")
	void poll() {
		relay.runOnce();
	}

}

package py.bancoprueba.banking.notifications.application.ports.input;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.usecases.FindAccountOwnersUseCase;
import py.bancoprueba.banking.notifications.application.ports.output.NotificationOutputPort;
import py.bancoprueba.banking.notifications.application.ports.output.ProcessedEventOutputPort;
import py.bancoprueba.banking.notifications.application.usecases.HandleTransferEventUseCase;
import py.bancoprueba.banking.notifications.domain.entity.Notification;
import py.bancoprueba.banking.shared.events.TransferEventMessage;

/**
 * The idempotent consumer (ADR-026, D5). It runs in its OWN transaction ({@code REQUIRES_NEW}), as if it were another
 * service: it commits before the relay marks the event as published. If the application dies in between, the relay
 * publishes the event again (at-least-once) and this class must not repeat the effect. So the first thing it does is
 * record the event id in {@code tbq_processed_events} (primary key): if it was already there, it returns without
 * doing anything. The id and the notices are written together, so either both exist or neither does.
 */
@Service
public class HandleTransferEventInputPort implements HandleTransferEventUseCase {

	private static final Logger log = LoggerFactory.getLogger(HandleTransferEventInputPort.class);

	private final ProcessedEventOutputPort processed;

	private final NotificationOutputPort notifications;

	private final FindAccountOwnersUseCase owners;

	private final Clock clock;

	public HandleTransferEventInputPort(ProcessedEventOutputPort processed, NotificationOutputPort notifications,
			FindAccountOwnersUseCase owners, Clock clock) {
		this.processed = processed;
		this.notifications = notifications;
		this.owners = owners;
		this.clock = clock;
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void handle(TransferEventMessage event) {
		Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
		if (!processed.register(event.eventId(), now)) {
			log.info("event {} was already processed", event.eventId());
			return;
		}
		Map<UUID, UUID> accountOwners = owners.find(List.of(event.sourceAccountId(), event.destinationAccountId()));
		UUID sender = accountOwners.get(event.sourceAccountId());
		UUID receiver = accountOwners.get(event.destinationAccountId());
		switch (event.type()) {
			case TRANSFER_COMPLETED -> {
				if (receiver != null) {
					notifications.insert(Notification.received(receiver, event.eventId(),
							event.receivedCurrency(), event.receivedAmount(), event.sourceMaskedNumber(), now));
				}
				if (sender != null) {
					notifications.insert(Notification.sent(sender, event.eventId(), event.currency(), event.amount(),
							event.destinationMaskedNumber(), now));
				}
			}
			case TRANSFER_REVERSED -> {
				// Each owner sees the amount in the currency of their own account.
				if (sender != null) {
					notifications.insert(Notification.reversed(sender, event.eventId(), event.currency(),
							event.amount(), event.sourceMaskedNumber(), event.destinationMaskedNumber(), now));
				}
				if (receiver != null) {
					notifications.insert(Notification.reversed(receiver, event.eventId(), event.receivedCurrency(),
							event.receivedAmount(), event.sourceMaskedNumber(), event.destinationMaskedNumber(), now));
				}
			}
		}
	}

}

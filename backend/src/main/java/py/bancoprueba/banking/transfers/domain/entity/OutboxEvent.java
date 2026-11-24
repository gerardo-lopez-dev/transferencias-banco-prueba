package py.bancoprueba.banking.transfers.domain.entity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.shared.events.TransferEventMessage;
import py.bancoprueba.banking.shared.events.TransferEventType;
import py.bancoprueba.banking.transfers.domain.vo.OutboxStatus;
import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;

/**
 * An event waiting to be published (transactional outbox, ADR-026). It is born {@code PENDING} in the same transaction
 * as the money movement. Immutable: each step returns a new state. Its payload is the {@link TransferEventMessage},
 * which only has masked numbers.
 *
 * @param lastError the TYPE of the last exception, never its message or any data
 */
public record OutboxEvent(UUID id, UUID aggregateId, TransferEventMessage message, OutboxStatus status, int attempts,
		Instant nextAttemptAt, String lastError, Instant createdAt, Instant publishedAt) {

	private static final int MAX_ERROR_LENGTH = 200;

	public OutboxEvent {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(aggregateId, "aggregateId");
		Objects.requireNonNull(message, "message");
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(nextAttemptAt, "nextAttemptAt");
		Objects.requireNonNull(createdAt, "createdAt");
		if (attempts < 0) {
			throw new IllegalArgumentException("attempts cannot be negative");
		}
		if (!id.equals(message.eventId())) {
			throw new IllegalArgumentException("The event id and the message id must be the same");
		}
	}

	/** The event of a transfer that was just completed. The numbers go in masked, the amount as text with its scale. */
	public static OutboxEvent transferCompleted(UUID eventId, Transfer transfer, String sourceMaskedNumber,
			String destinationMaskedNumber) {
		return pending(eventId, TransferEventType.TRANSFER_COMPLETED, transfer, sourceMaskedNumber,
				destinationMaskedNumber, transfer.completedAt());
	}

	/** The event of a transfer that was just reversed. */
	public static OutboxEvent transferReversed(UUID eventId, Transfer transfer, String sourceMaskedNumber,
			String destinationMaskedNumber) {
		return pending(eventId, TransferEventType.TRANSFER_REVERSED, transfer, sourceMaskedNumber,
				destinationMaskedNumber, transfer.reversedAt());
	}

	private static OutboxEvent pending(UUID eventId, TransferEventType type, Transfer transfer,
			String sourceMaskedNumber, String destinationMaskedNumber, Instant occurredAt) {
		TransferEventMessage message = new TransferEventMessage(eventId, type, occurredAt, transfer.id(),
				transfer.sourceAccountId(), transfer.destinationAccountId(), sourceMaskedNumber,
				destinationMaskedNumber, transfer.amount().amount().toPlainString(),
				transfer.amount().currency().name(), transfer.credited().amount().toPlainString(),
				transfer.credited().currency().name());
		return new OutboxEvent(eventId, transfer.id(), message, OutboxStatus.PENDING, 0, occurredAt, null, occurredAt,
				null);
	}

	/** Delivered: it will not be taken again. */
	public OutboxEvent published(Instant now) {
		return new OutboxEvent(id, aggregateId, message, OutboxStatus.PUBLISHED, attempts, nextAttemptAt, lastError,
				createdAt, now);
	}

	/**
	 * One more failed attempt: it waits longer each time (policy), and after the last allowed attempt it becomes
	 * {@code FAILED} (dead letter) so that a person looks at it.
	 */
	public OutboxEvent failedAttempt(Instant now, String errorType, RelayPolicy policy) {
		int made = attempts + 1;
		boolean exhausted = made >= policy.maxAttempts();
		String error = errorType.length() > MAX_ERROR_LENGTH ? errorType.substring(0, MAX_ERROR_LENGTH) : errorType;
		return new OutboxEvent(id, aggregateId, message, exhausted ? OutboxStatus.FAILED : OutboxStatus.PENDING, made,
				exhausted ? nextAttemptAt : now.plus(policy.backoff(attempts)), error, createdAt, null);
	}

}

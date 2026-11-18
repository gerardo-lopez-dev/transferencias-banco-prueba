package py.bancoprueba.banking.shared.events;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The contract of a transfer event (version 1): what the {@code transfers} module publishes and the
 * {@code notifications} module consumes. Account numbers travel masked ({@code ****1234}), never complete
 * (CONSTITUTION §II.4). The amount is text with the scale of its currency, never a number.
 *
 * @param eventId       identity of the event: the consumer uses it to ignore a repetition
 * @param sourceAccountId      opaque id of the account that was debited
 * @param destinationAccountId opaque id of the account that was credited
 */
public record TransferEventMessage(UUID eventId, TransferEventType type, Instant occurredAt, UUID transferId,
		UUID sourceAccountId, UUID destinationAccountId, String sourceMaskedNumber, String destinationMaskedNumber,
		String amount, String currency) {

	public TransferEventMessage {
		Objects.requireNonNull(eventId, "eventId");
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(occurredAt, "occurredAt");
		Objects.requireNonNull(transferId, "transferId");
		Objects.requireNonNull(sourceAccountId, "sourceAccountId");
		Objects.requireNonNull(destinationAccountId, "destinationAccountId");
		Objects.requireNonNull(sourceMaskedNumber, "sourceMaskedNumber");
		Objects.requireNonNull(destinationMaskedNumber, "destinationMaskedNumber");
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(currency, "currency");
	}

}

package py.bancoprueba.banking.notifications.domain.entity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.notifications.domain.vo.AmountText;

/**
 * A notice for a customer, born from one transfer event. The text carries masked numbers only. Immutable.
 *
 * @param eventId the event that produced it (so the notices of one event can be traced)
 */
public record Notification(UUID id, UUID customerId, UUID eventId, String message, Instant createdAt) {

	public static final int MAX_MESSAGE_LENGTH = 200;

	public Notification {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(customerId, "customerId");
		Objects.requireNonNull(eventId, "eventId");
		Objects.requireNonNull(message, "message");
		Objects.requireNonNull(createdAt, "createdAt");
		if (message.isBlank() || message.length() > MAX_MESSAGE_LENGTH) {
			throw new IllegalArgumentException("The message must have between 1 and " + MAX_MESSAGE_LENGTH + " characters");
		}
	}

	/** To the receiver: «Recibiste PYG 1.500.000 de ****1234.» */
	public static Notification received(UUID customerId, UUID eventId, String currency, String amount,
			String fromMasked, Instant now) {
		return new Notification(UUID.randomUUID(), customerId, eventId,
				"Recibiste " + AmountText.of(currency, amount) + " de " + fromMasked + ".", now);
	}

	/** To the sender: «Enviaste PYG 1.500.000 a ****4321.» */
	public static Notification sent(UUID customerId, UUID eventId, String currency, String amount, String toMasked,
			Instant now) {
		return new Notification(UUID.randomUUID(), customerId, eventId,
				"Enviaste " + AmountText.of(currency, amount) + " a " + toMasked + ".", now);
	}

	/** To both: «Se reversó la transferencia de PYG 1.500.000 entre ****1234 y ****4321.» */
	public static Notification reversed(UUID customerId, UUID eventId, String currency, String amount,
			String sourceMasked, String destinationMasked, Instant now) {
		return new Notification(UUID.randomUUID(), customerId, eventId, "Se reversó la transferencia de "
				+ AmountText.of(currency, amount) + " entre " + sourceMasked + " y " + destinationMasked + ".", now);
	}

}

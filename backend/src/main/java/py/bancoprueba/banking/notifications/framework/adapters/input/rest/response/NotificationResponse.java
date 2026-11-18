package py.bancoprueba.banking.notifications.framework.adapters.input.rest.response;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.notifications.domain.entity.Notification;

/** A notice as the API shows it: its text (masked numbers only) and when it was created. */
public record NotificationResponse(UUID id, String message, Instant createdAt) {

	public static NotificationResponse from(Notification notification) {
		return new NotificationResponse(notification.id(), notification.message(), notification.createdAt());
	}

}

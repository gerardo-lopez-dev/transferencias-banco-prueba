package py.bancoprueba.banking.notifications.application.ports.input;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.notifications.application.ports.output.NotificationOutputPort;
import py.bancoprueba.banking.notifications.application.usecases.ListCustomerNotificationsUseCase;
import py.bancoprueba.banking.notifications.domain.entity.Notification;

/** Use case: the latest notices of a customer. The customer comes from the token, so it only ever sees its own. */
@Service
@Transactional(readOnly = true)
public class ListCustomerNotificationsInputPort implements ListCustomerNotificationsUseCase {

	private final NotificationOutputPort notifications;

	public ListCustomerNotificationsInputPort(NotificationOutputPort notifications) {
		this.notifications = notifications;
	}

	@Override
	public List<Notification> list(UUID customerId, int size) {
		return notifications.findLatest(customerId, size);
	}

}

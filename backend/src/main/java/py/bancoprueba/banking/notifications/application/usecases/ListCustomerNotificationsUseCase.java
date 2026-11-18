package py.bancoprueba.banking.notifications.application.usecases;

import java.util.List;
import java.util.UUID;

import py.bancoprueba.banking.notifications.domain.entity.Notification;

/** Use case: the latest notices of a customer, newest first. */
public interface ListCustomerNotificationsUseCase {

	/** @param size how many, at least 1 (the web layer bounds it to 50) */
	List<Notification> list(UUID customerId, int size);

}

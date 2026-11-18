package py.bancoprueba.banking.notifications.application.ports.output;

import java.util.List;
import java.util.UUID;

import py.bancoprueba.banking.notifications.domain.entity.Notification;

/** Outbound port: storage of the notices. */
public interface NotificationOutputPort {

	/** Writes a notice in the CURRENT transaction. */
	void insert(Notification notification);

	/** The latest notices of the customer (and only of that customer), newest first. */
	List<Notification> findLatest(UUID customerId, int size);

}

package py.bancoprueba.banking.notifications.framework.adapters.output.mssql;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.notifications.application.ports.output.NotificationOutputPort;
import py.bancoprueba.banking.notifications.domain.entity.Notification;
import py.bancoprueba.banking.notifications.framework.adapters.output.mssql.data.NotificationData;
import py.bancoprueba.banking.notifications.framework.adapters.output.mssql.repository.NotificationRepository;

@Repository
class NotificationMssqlAdapter implements NotificationOutputPort {

	private final NotificationRepository repository;

	private final EntityManager entityManager;

	NotificationMssqlAdapter(NotificationRepository repository, EntityManager entityManager) {
		this.repository = repository;
		this.entityManager = entityManager;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void insert(Notification notification) {
		// persist, not save: the id is ours, and save() would first SELECT to decide between insert and merge.
		entityManager.persist(new NotificationData(notification.id(), notification.customerId(),
				notification.eventId(), notification.message(), utc(notification.createdAt())));
		entityManager.flush();
	}

	@Override
	public List<Notification> findLatest(UUID customerId, int size) {
		return repository.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, PageRequest.of(0, size))
			.stream()
			.map(data -> new Notification(data.getId(), data.getCustomerId(), data.getEventId(), data.getMessage(),
					data.getCreatedAt().toInstant(ZoneOffset.UTC)))
			.toList();
	}

	/** DATETIME2(3) keeps milliseconds: the instant is cut to them, in UTC. */
	private static LocalDateTime utc(Instant instant) {
		return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
	}

}

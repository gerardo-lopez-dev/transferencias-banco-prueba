package py.bancoprueba.banking.notifications.framework.adapters.output.mssql.data;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Nationalized;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Row of {@code notifications.tbq_notifications}. Written once, never changed. */
@Entity
@Immutable
@Table(schema = "notifications", name = "tbq_notifications")
public class NotificationData {

	@Id
	private UUID id;

	@Column(name = "customer_id", nullable = false)
	private UUID customerId;

	@Column(name = "event_id", nullable = false)
	private UUID eventId;

	@Nationalized
	@Column(nullable = false, length = 200)
	private String message;

	/** UTC wall-clock time, matching the DATETIME2 column. */
	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected NotificationData() {
	}

	public NotificationData(UUID id, UUID customerId, UUID eventId, String message, LocalDateTime createdAt) {
		this.id = id;
		this.customerId = customerId;
		this.eventId = eventId;
		this.message = message;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getCustomerId() {
		return customerId;
	}

	public UUID getEventId() {
		return eventId;
	}

	public String getMessage() {
		return message;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

}

package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.Nationalized;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Row of {@code transfers.tbq_outbox}. Mutable only in its delivery state: status, attempts, next attempt, error, date. */
@Entity
@Table(schema = "transfers", name = "tbq_outbox")
public class OutboxData {

	@Id
	private UUID id;

	@Column(name = "aggregate_id", nullable = false)
	private UUID aggregateId;

	@Column(name = "event_type", nullable = false, length = 40)
	private String eventType;

	/** The JSON of the event contract (masked numbers only). */
	@Nationalized
	@Column(nullable = false)
	private String payload;

	@Column(nullable = false, length = 10)
	private String status;

	@Column(nullable = false)
	private int attempts;

	/** UTC wall-clock time, matching the DATETIME2 column. */
	@Column(name = "next_attempt_at", nullable = false)
	private LocalDateTime nextAttemptAt;

	@Column(name = "last_error", length = 200)
	private String lastError;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "published_at")
	private LocalDateTime publishedAt;

	protected OutboxData() {
	}

	public OutboxData(UUID id, UUID aggregateId, String eventType, String payload, String status, int attempts,
			LocalDateTime nextAttemptAt, String lastError, LocalDateTime createdAt, LocalDateTime publishedAt) {
		this.id = id;
		this.aggregateId = aggregateId;
		this.eventType = eventType;
		this.payload = payload;
		this.status = status;
		this.attempts = attempts;
		this.nextAttemptAt = nextAttemptAt;
		this.lastError = lastError;
		this.createdAt = createdAt;
		this.publishedAt = publishedAt;
	}

	/** The only change an event accepts after it was written: how its delivery is going. */
	public void applyDelivery(String status, int attempts, LocalDateTime nextAttemptAt, String lastError,
			LocalDateTime publishedAt) {
		this.status = status;
		this.attempts = attempts;
		this.nextAttemptAt = nextAttemptAt;
		this.lastError = lastError;
		this.publishedAt = publishedAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getAggregateId() {
		return aggregateId;
	}

	public String getEventType() {
		return eventType;
	}

	public String getPayload() {
		return payload;
	}

	public String getStatus() {
		return status;
	}

	public int getAttempts() {
		return attempts;
	}

	public LocalDateTime getNextAttemptAt() {
		return nextAttemptAt;
	}

	public String getLastError() {
		return lastError;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getPublishedAt() {
		return publishedAt;
	}

}

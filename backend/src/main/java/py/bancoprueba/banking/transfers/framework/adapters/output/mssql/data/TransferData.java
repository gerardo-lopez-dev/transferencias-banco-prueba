package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.Nationalized;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Row of {@code transfers.tbq_transfers}. Mutable only in its outcome: status, reason and completion date. */
@Entity
@Table(schema = "transfers", name = "tbq_transfers")
public class TransferData {

	@Id
	private UUID id;

	@Column(name = "customer_id", nullable = false)
	private UUID customerId;

	@Column(name = "source_account_id", nullable = false)
	private UUID sourceAccountId;

	@Column(name = "destination_account_id")
	private UUID destinationAccountId;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "destination_last4", nullable = false, length = 4)
	private String destinationLast4;

	@Column(nullable = false, precision = 19, scale = 4)
	private BigDecimal amount;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 3)
	private String currency;

	@Nationalized
	@Column(length = 140)
	private String description;

	@Column(nullable = false, length = 12)
	private String status;

	@Column(name = "rejection_reason", length = 40)
	private String rejectionReason;

	/** UTC wall-clock time, matching the DATETIME2 column. */
	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "completed_at")
	private LocalDateTime completedAt;

	protected TransferData() {
	}

	public TransferData(UUID id, UUID customerId, UUID sourceAccountId, UUID destinationAccountId,
			String destinationLast4, BigDecimal amount, String currency, String description, String status,
			String rejectionReason, LocalDateTime createdAt, LocalDateTime completedAt) {
		this.id = id;
		this.customerId = customerId;
		this.sourceAccountId = sourceAccountId;
		this.destinationAccountId = destinationAccountId;
		this.destinationLast4 = destinationLast4;
		this.amount = amount;
		this.currency = currency;
		this.description = description;
		this.status = status;
		this.rejectionReason = rejectionReason;
		this.createdAt = createdAt;
		this.completedAt = completedAt;
	}

	/** The only change a transfer goes through: its outcome. */
	public void applyOutcome(String status, String rejectionReason, LocalDateTime completedAt) {
		this.status = status;
		this.rejectionReason = rejectionReason;
		this.completedAt = completedAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getCustomerId() {
		return customerId;
	}

	public UUID getSourceAccountId() {
		return sourceAccountId;
	}

	public UUID getDestinationAccountId() {
		return destinationAccountId;
	}

	public String getDestinationLast4() {
		return destinationLast4;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public String getCurrency() {
		return currency;
	}

	public String getDescription() {
		return description;
	}

	public String getStatus() {
		return status;
	}

	public String getRejectionReason() {
		return rejectionReason;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public LocalDateTime getCompletedAt() {
		return completedAt;
	}

}

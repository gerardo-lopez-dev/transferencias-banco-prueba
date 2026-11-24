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

/** Row of {@code transfers.tbq_transfers}. Mutable only in its outcome: status, reason, completion date, conversion and reversal data. */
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

	@Column(name = "reversed_at")
	private LocalDateTime reversedAt;

	@Nationalized
	@Column(name = "reversed_by", length = 50)
	private String reversedBy;

	@Nationalized
	@Column(name = "reversal_reason", length = 140)
	private String reversalReason;

	/** The rate row used, a copy of its value and the converted amount: all five are null or none is (D2). */
	@Column(name = "exchange_rate_id")
	private UUID exchangeRateId;

	@Column(name = "exchange_rate", precision = 19, scale = 6)
	private BigDecimal exchangeRate;

	@Column(name = "rate_side", length = 4)
	private String rateSide;

	@Column(name = "credited_amount", precision = 19, scale = 4)
	private BigDecimal creditedAmount;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "credited_currency", length = 3)
	private String creditedCurrency;

	protected TransferData() {
	}

	public TransferData(UUID id, UUID customerId, UUID sourceAccountId, UUID destinationAccountId,
			String destinationLast4, BigDecimal amount, String currency, String description, String status,
			String rejectionReason, LocalDateTime createdAt, LocalDateTime completedAt, LocalDateTime reversedAt,
			String reversedBy, String reversalReason, UUID exchangeRateId, BigDecimal exchangeRate, String rateSide,
			BigDecimal creditedAmount, String creditedCurrency) {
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
		this.reversedAt = reversedAt;
		this.reversedBy = reversedBy;
		this.reversalReason = reversalReason;
		this.exchangeRateId = exchangeRateId;
		this.exchangeRate = exchangeRate;
		this.rateSide = rateSide;
		this.creditedAmount = creditedAmount;
		this.creditedCurrency = creditedCurrency;
	}

	/** The only change a transfer goes through: its outcome (and, for a reversal, who reversed it and when). */
	public void applyOutcome(String status, String rejectionReason, LocalDateTime completedAt,
			LocalDateTime reversedAt, String reversedBy, String reversalReason, UUID exchangeRateId,
			BigDecimal exchangeRate, String rateSide, BigDecimal creditedAmount, String creditedCurrency) {
		this.status = status;
		this.rejectionReason = rejectionReason;
		this.completedAt = completedAt;
		this.reversedAt = reversedAt;
		this.reversedBy = reversedBy;
		this.reversalReason = reversalReason;
		this.exchangeRateId = exchangeRateId;
		this.exchangeRate = exchangeRate;
		this.rateSide = rateSide;
		this.creditedAmount = creditedAmount;
		this.creditedCurrency = creditedCurrency;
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

	public LocalDateTime getReversedAt() {
		return reversedAt;
	}

	public String getReversedBy() {
		return reversedBy;
	}

	public String getReversalReason() {
		return reversalReason;
	}

	public UUID getExchangeRateId() {
		return exchangeRateId;
	}

	public BigDecimal getExchangeRate() {
		return exchangeRate;
	}

	public String getRateSide() {
		return rateSide;
	}

	public BigDecimal getCreditedAmount() {
		return creditedAmount;
	}

	public String getCreditedCurrency() {
		return creditedCurrency;
	}

}

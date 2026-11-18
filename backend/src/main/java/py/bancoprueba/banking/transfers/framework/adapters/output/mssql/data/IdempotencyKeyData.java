package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Row of {@code transfers.tbq_idempotency_keys}. Read only through JPA: it is written with a native
 * {@code INSERT ... WHERE NOT EXISTS} that does not fail on a duplicate key (see {@code IdempotencyMssqlAdapter}).
 */
@Entity
@Immutable
@Table(schema = "transfers", name = "tbq_idempotency_keys")
public class IdempotencyKeyData {

	@EmbeddedId
	private IdempotencyKeyId id;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 64)
	private String fingerprint;

	@Column(name = "transfer_id", nullable = false)
	private UUID transferId;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected IdempotencyKeyData() {
	}

	public IdempotencyKeyId getId() {
		return id;
	}

	public String getFingerprint() {
		return fingerprint;
	}

	public UUID getTransferId() {
		return transferId;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

}

package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Composite primary key of {@code tbq_idempotency_keys}: the key is unique per customer. */
@Embeddable
public record IdempotencyKeyId(@Column(name = "customer_id", nullable = false) UUID customerId,
		@Column(name = "idempotency_key", nullable = false) UUID idempotencyKey) {
}

package py.bancoprueba.banking.transfers.domain.entity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RequestFingerprint;

/** The memory of an idempotency key: which request body it was first used with and which transfer it produced. */
public record IdempotencyRecord(UUID customerId, IdempotencyKey key, RequestFingerprint fingerprint, UUID transferId,
		Instant createdAt) {

	public IdempotencyRecord {
		Objects.requireNonNull(customerId, "customerId");
		Objects.requireNonNull(key, "key");
		Objects.requireNonNull(fingerprint, "fingerprint");
		Objects.requireNonNull(transferId, "transferId");
		Objects.requireNonNull(createdAt, "createdAt");
	}

	/** Whether a new request with this fingerprint is a repetition of the original one (and not a reuse of the key). */
	public boolean matches(RequestFingerprint other) {
		return fingerprint.equals(other);
	}

}

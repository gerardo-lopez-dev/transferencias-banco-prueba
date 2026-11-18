package py.bancoprueba.banking.transfers.application.ports.output;

import java.util.Optional;
import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.entity.IdempotencyRecord;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * Outbound port: memory of the idempotency keys, unique per customer.
 *
 * <h2>Contract for two requests with the same key at the same time</h2>
 * {@link #insert} never throws for a duplicate key: it returns {@link InsertResult.AlreadyExists}. When the other
 * request is still running, the call WAITS until that request commits or rolls back (the key is locked), so a
 * result of {@code AlreadyExists} always means the other request has already committed its key.
 * <p>
 * When the caller gets {@code AlreadyExists}, the transaction is still usable but holds work that must not be kept
 * (the caller has already inserted its own {@code PENDIENTE} transfer, which no key points to). The caller must:
 * <ol>
 * <li>roll back its whole transaction (for example by throwing an unchecked exception out of the
 * {@code @Transactional} method, or {@code setRollbackOnly});</li>
 * <li>outside that transaction, open a NEW (read-only) transaction and call {@link #find};</li>
 * <li>answer from the record found, as for any repetition (same fingerprint: the original result; another
 * fingerprint: {@code IDEMPOTENCY_KEY_REUSED}).</li>
 * </ol>
 * The re-read has to be in a new transaction because the rolled back one is finished.
 */
public interface IdempotencyOutputPort {

	/** The record of a key, as committed by another transaction (or by this one). */
	Optional<IdempotencyRecord> find(UUID customerId, IdempotencyKey key);

	/**
	 * Stores the key of a request that is starting. Joins the caller's transaction (fails without one).
	 *
	 * @return {@code Inserted}, or {@code AlreadyExists} when the customer already used the key (see the contract above)
	 */
	InsertResult insert(IdempotencyRecord record);

	/** Typed outcome of {@link #insert}: a duplicate key is a result, not an exception. */
	sealed interface InsertResult {

		/** The key was stored: this request is the first one with it. */
		record Inserted() implements InsertResult {
		}

		/** The customer already used this key: the caller must roll back and re-read it ({@link #find}). */
		record AlreadyExists() implements InsertResult {
		}

	}

}

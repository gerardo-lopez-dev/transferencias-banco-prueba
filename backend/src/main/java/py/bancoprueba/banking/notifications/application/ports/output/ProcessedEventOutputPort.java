package py.bancoprueba.banking.notifications.application.ports.output;

import java.time.Instant;
import java.util.UUID;

/** Outbound port: the ids of the events this consumer already handled (the idempotency guard). */
public interface ProcessedEventOutputPort {

	/**
	 * Records the event as handled, in the CURRENT transaction, unless it already was. A second caller with the same
	 * id waits for the first one to finish and then gets {@code false}. No exception is used to tell a duplicate:
	 * it would mark the transaction rollback-only.
	 *
	 * @return {@code true} if this call recorded it (first time), {@code false} if it was already there
	 */
	boolean register(UUID eventId, Instant processedAt);

}

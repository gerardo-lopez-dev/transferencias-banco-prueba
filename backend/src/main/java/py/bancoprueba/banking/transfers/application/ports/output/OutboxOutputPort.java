package py.bancoprueba.banking.transfers.application.ports.output;

import java.time.Instant;
import java.util.List;

import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;

/** Outbound port: the transactional outbox table. Everything here runs inside a transaction of the caller. */
public interface OutboxOutputPort {

	/** Writes a new event in the CURRENT transaction (the one that moves the money). Fails if there is none. */
	void append(OutboxEvent event);

	/**
	 * Takes, and locks until the end of the transaction, up to {@code batchSize} {@code PENDING} events that are due
	 * ({@code nextAttemptAt <= now}), oldest first. Events locked by another relay are skipped, not waited for.
	 */
	List<OutboxEvent> lockDue(Instant now, int batchSize);

	/** Saves the new delivery state of an event that {@link #lockDue} returned in this transaction. */
	void update(OutboxEvent event);

	/** How many events are waiting ({@code PENDING}). Read only. */
	long countPending();

}

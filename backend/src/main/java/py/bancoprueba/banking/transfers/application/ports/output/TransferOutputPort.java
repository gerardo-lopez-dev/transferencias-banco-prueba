package py.bancoprueba.banking.transfers.application.ports.output;

import java.util.Optional;
import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Outbound port: transfer storage. Unlike the ledger, {@code tbq_transfers} is NOT append-only: a transfer is
 * inserted {@code PENDIENTE}, updated once to {@code COMPLETADA} or {@code RECHAZADA}, and a {@code COMPLETADA} one can be updated once more to {@code REVERSADA}. Both methods join the
 * caller's transaction (they fail without one).
 */
public interface TransferOutputPort {

	/** Inserts a new transfer (normally {@code PENDIENTE}). */
	void insert(Transfer transfer);

	/** Writes the outcome of an existing transfer: its status, rejection reason, completion date and reversal data. */
	void update(Transfer transfer);

	Optional<Transfer> findById(UUID id);

	/**
	 * Reads the transfer and locks its row until the end of the transaction ({@code UPDLOCK, HOLDLOCK, ROWLOCK}): a
	 * second caller for the same transfer waits here, and then reads the state the first one left. It is the first
	 * lock of a reversal (D4). Needs the caller's transaction.
	 */
	Optional<Transfer> lockById(UUID id);

}

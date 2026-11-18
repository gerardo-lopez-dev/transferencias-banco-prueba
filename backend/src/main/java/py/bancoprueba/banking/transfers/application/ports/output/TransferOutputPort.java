package py.bancoprueba.banking.transfers.application.ports.output;

import java.util.Optional;
import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Outbound port: transfer storage. Unlike the ledger, {@code tbq_transfers} is NOT append-only: a transfer is
 * inserted {@code PENDIENTE} and updated once to {@code COMPLETADA} or {@code RECHAZADA}. Both methods join the
 * caller's transaction (they fail without one).
 */
public interface TransferOutputPort {

	/** Inserts a new transfer (normally {@code PENDIENTE}). */
	void insert(Transfer transfer);

	/** Writes the outcome of an existing transfer: its status, rejection reason and completion date. */
	void update(Transfer transfer);

	Optional<Transfer> findById(UUID id);

}

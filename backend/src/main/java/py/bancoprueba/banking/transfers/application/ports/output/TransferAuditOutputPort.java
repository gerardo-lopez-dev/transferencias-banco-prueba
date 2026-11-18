package py.bancoprueba.banking.transfers.application.ports.output;

import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Outbound port: leaves the audit trail of a transfer (D9). It joins the caller's transaction, so the event
 * commits or rolls back with the transfer. The actor and the request data come from the adapter.
 */
public interface TransferAuditOutputPort {

	void completed(Transfer transfer);

	void rejected(Transfer transfer);

	/** An operator reversed the transfer. Joins the transaction of the reversal (the event is its record). */
	void reversed(Transfer transfer);

	/**
	 * A reversal was refused ({@code resultCode} is the reason: {@code REVERSAL_WINDOW_EXPIRED}, ...). Own transaction,
	 * so the event survives the rollback of the reversal. It never carries the free text of the operator.
	 */
	void reversalRejected(UUID transferId, String resultCode);

	/** A customer asked for a transfer that is not theirs. Own transaction, so it survives the 404. */
	void foreignAccess(UUID transferId);

}

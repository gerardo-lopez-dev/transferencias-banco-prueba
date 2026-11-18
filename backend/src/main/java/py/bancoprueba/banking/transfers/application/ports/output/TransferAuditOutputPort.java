package py.bancoprueba.banking.transfers.application.ports.output;

import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Outbound port: leaves the audit trail of a transfer (D9). It joins the caller's transaction, so the event
 * commits or rolls back with the transfer. The actor and the request data come from the adapter.
 */
public interface TransferAuditOutputPort {

	void completed(Transfer transfer);

	void rejected(Transfer transfer);

}

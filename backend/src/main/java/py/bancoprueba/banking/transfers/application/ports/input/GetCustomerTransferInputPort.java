package py.bancoprueba.banking.transfers.application.ports.input;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.GetCustomerTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException;

/**
 * Use case: one transfer of a customer. A missing transfer and another customer's transfer give the same
 * {@link TransferNotFoundException}, so the client cannot tell them apart (ADR-008). The foreign one is audited first
 * ({@code TRANSFER_ACCESS_DENIED}), because the bank must know about the attempt (CONSTITUTION §II.1).
 */
@Service
@Transactional(readOnly = true)
public class GetCustomerTransferInputPort implements GetCustomerTransferUseCase {

	private final TransferOutputPort transfers;

	private final TransferAuditOutputPort audit;

	private final TransferDetailsReader details;

	GetCustomerTransferInputPort(TransferOutputPort transfers, TransferAuditOutputPort audit,
			TransferDetailsReader details) {
		this.transfers = transfers;
		this.audit = audit;
		this.details = details;
	}

	@Override
	public TransferDetails get(UUID customerId, UUID transferId) {
		Transfer transfer = transfers.findById(transferId).orElseThrow(TransferNotFoundException::new);
		if (!transfer.customerId().equals(customerId)) {
			audit.foreignAccess(transferId);
			throw new TransferNotFoundException();
		}
		return details.details(transfer);
	}

}

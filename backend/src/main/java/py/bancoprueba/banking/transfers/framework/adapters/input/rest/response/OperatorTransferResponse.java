package py.bancoprueba.banking.transfers.framework.adapters.input.rest.response;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.transfers.application.usecases.OperatorTransfer;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Transfer as the operator sees it: everything in {@link TransferResponse}, plus the username of the customer (no
 * name, no document number) and whether it can be reversed now.
 */
public record OperatorTransferResponse(UUID id, String status, String sourceMaskedNumber,
		String destinationMaskedNumber, String amount, String currency, String description, String rejectionReason,
		Instant createdAt, Instant completedAt, Instant reversedAt, String reversedBy, String creditedAmount,
		String creditedCurrency, String exchangeRate, String rateSide, String customerUsername, boolean reversible) {

	public static OperatorTransferResponse from(OperatorTransfer item) {
		Transfer transfer = item.details().transfer();
		TransferResponse base = TransferResponse.from(item.details());
		return new OperatorTransferResponse(base.id(), base.status(), base.sourceMaskedNumber(),
				base.destinationMaskedNumber(), base.amount(), base.currency(), base.description(),
				base.rejectionReason(), transfer.createdAt(), transfer.completedAt(), transfer.reversedAt(),
				transfer.reversedBy(), base.creditedAmount(), base.creditedCurrency(), base.exchangeRate(),
				base.rateSide(), item.customerUsername(), item.reversible());
	}

}

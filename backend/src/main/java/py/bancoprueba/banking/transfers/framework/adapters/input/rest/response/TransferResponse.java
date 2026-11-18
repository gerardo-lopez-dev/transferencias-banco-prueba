package py.bancoprueba.banking.transfers.framework.adapters.input.rest.response;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Transfer as the API shows it: numbers masked ({@code ****1234}) and the amount as plain text with the scale of its
 * currency, never a JSON number. {@code rejectionReason}, {@code reversedAt} and {@code reversedBy} are {@code null}
 * unless they apply. The free text of a reversal is not shown.
 */
public record TransferResponse(UUID id, String status, String sourceMaskedNumber, String destinationMaskedNumber,
		String amount, String currency, String description, String rejectionReason, Instant createdAt,
		Instant completedAt, Instant reversedAt, String reversedBy) {

	public static TransferResponse from(Transfer transfer, String sourceMaskedNumber) {
		return new TransferResponse(transfer.id(), transfer.status().name(), sourceMaskedNumber,
				"****" + transfer.destinationLast4(), transfer.amount().amount().toPlainString(),
				transfer.amount().currency().name(), transfer.description(),
				transfer.rejectionReason() == null ? null : transfer.rejectionReason().name(), transfer.createdAt(),
				transfer.completedAt(), transfer.reversedAt(), transfer.reversedBy());
	}

	public static TransferResponse from(TransferDetails details) {
		return from(details.transfer(), details.sourceMaskedNumber());
	}

}

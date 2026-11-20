package py.bancoprueba.banking.transfers.framework.adapters.input.rest.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/**
 * Transfer as the API shows it: numbers masked ({@code ****1234}) and the amount as plain text with the scale of its
 * currency, never a JSON number. {@code rejectionReason}, {@code reversedAt} and {@code reversedBy} are {@code null}
 * unless they apply. The free text of a reversal is not shown. {@code creditedAmount} and {@code creditedCurrency}
 * are {@code null} unless the transfer is {@code COMPLETADA} or {@code REVERSADA}; {@code exchangeRate} (text,
 * never a JSON number) and {@code rateSide} are {@code null} unless the currencies differ.
 */
public record TransferResponse(UUID id, String status, String sourceMaskedNumber, String destinationMaskedNumber,
		String amount, String currency, String description, String rejectionReason, Instant createdAt,
		Instant completedAt, Instant reversedAt, String reversedBy, String creditedAmount, String creditedCurrency,
		String exchangeRate, String rateSide) {

	public static TransferResponse from(Transfer transfer, String sourceMaskedNumber) {
		boolean done = transfer.status() == TransferStatus.COMPLETADA || transfer.status() == TransferStatus.REVERSADA;
		Conversion conversion = transfer.conversion();
		return new TransferResponse(transfer.id(), transfer.status().name(), sourceMaskedNumber,
				"****" + transfer.destinationLast4(), transfer.amount().amount().toPlainString(),
				transfer.amount().currency().name(), transfer.description(),
				transfer.rejectionReason() == null ? null : transfer.rejectionReason().name(), transfer.createdAt(),
				transfer.completedAt(), transfer.reversedAt(), transfer.reversedBy(),
				done ? transfer.credited().amount().toPlainString() : null,
				done ? transfer.credited().currency().name() : null,
				conversion == null ? null : rateText(conversion.rate()),
				conversion == null ? null : conversion.side().name());
	}

	/** The rate as text without trailing zeros ("7400", "7300.5"), never in scientific notation. */
	public static String rateText(BigDecimal rate) {
		return rate.stripTrailingZeros().toPlainString();
	}

	public static TransferResponse from(TransferDetails details) {
		return from(details.transfer(), details.sourceMaskedNumber());
	}

}

package py.bancoprueba.banking.transfers.framework.adapters.input.rest.request;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import py.bancoprueba.banking.transfers.application.usecases.QuoteTransferCommand;

/**
 * Body of {@code POST /api/v1/transfers/quote}, as in the contract: the same fields and patterns as
 * {@link TransferRequest}, without the description. {@code toString} hides the number.
 */
public record TransferQuoteRequest(
		@NotNull(message = "Es obligatorio.") UUID sourceAccountId,
		@NotNull(message = "Es obligatorio.") @Pattern(regexp = "^\\d{8,20}$",
				message = "Debe tener entre 8 y 20 dígitos.") String destinationAccountNumber,
		@NotNull(message = "Es obligatorio.") @Pattern(regexp = "^\\d+(\\.\\d{1,2})?$",
				message = "Monto inválido.") String amount) {

	/** The customer comes from the token, never from this body. */
	public QuoteTransferCommand toCommand(UUID customerId) {
		return new QuoteTransferCommand(customerId, sourceAccountId, destinationAccountNumber, amount);
	}

	@Override
	public String toString() {
		return "TransferQuoteRequest[source=" + sourceAccountId + "]";
	}

}

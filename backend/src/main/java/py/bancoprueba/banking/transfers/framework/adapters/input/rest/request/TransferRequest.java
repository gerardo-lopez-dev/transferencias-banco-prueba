package py.bancoprueba.banking.transfers.framework.adapters.input.rest.request;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * Body of {@code POST /api/v1/transfers}, as in the contract. The amount is text (never a JSON number); its exact
 * scale depends on the currency of the source, so the domain validates it. {@code toString} hides the number.
 */
public record TransferRequest(
		@NotNull(message = "Es obligatorio.") UUID sourceAccountId,
		// Format only: 8 to 20 digits, nothing else ("1000001234" passes; "1000-0012", " 1000001234" fail).
		// Whether the account exists is checked by the use case.
		@NotNull(message = "Es obligatorio.") @Pattern(regexp = "^\\d{8,20}$",
				message = "Debe tener entre 8 y 20 dígitos.") String destinationAccountNumber,
		// Format only: digits with an optional "." and 1 or 2 decimals ("1500000" and "10.50" pass; "1.500.000",
		// "10,50", "-5" and "10." fail). The scale of the currency (PYG 0, USD 2) and "greater than zero" are
		// checked by the domain, so "10.5" passes here but is rejected for a PYG account.
		@NotNull(message = "Es obligatorio.") @Pattern(regexp = "^\\d+(\\.\\d{1,2})?$",
				message = "Monto inválido.") String amount,
		@Size(max = 140, message = "Máximo 140 caracteres.") String description) {

	/** The customer comes from the token, never from this body. */
	public TransferCommand toCommand(UUID customerId, IdempotencyKey key) {
		return new TransferCommand(customerId, key, sourceAccountId, destinationAccountNumber, amount, description);
	}

	@Override
	public String toString() {
		return "TransferRequest[source=" + sourceAccountId + "]";
	}

}

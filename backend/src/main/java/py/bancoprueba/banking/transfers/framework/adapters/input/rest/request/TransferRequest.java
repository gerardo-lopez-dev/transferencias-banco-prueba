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
		@NotNull(message = "Es obligatorio.") @Pattern(regexp = "^\\d{8,20}$",
				message = "Debe tener entre 8 y 20 dígitos.") String destinationAccountNumber,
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

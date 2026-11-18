package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * What the customer asks for. {@code customerId} comes from the token, never from the request body. The amount
 * stays as text until the currency of the source account is known.
 *
 * @param description what the customer wrote; blank becomes {@code null}
 */
public record TransferCommand(UUID customerId, IdempotencyKey idempotencyKey, UUID sourceAccountId,
		String destinationAccountNumber, String amount, String description) {

	public TransferCommand {
		Objects.requireNonNull(customerId, "customerId");
		Objects.requireNonNull(idempotencyKey, "idempotencyKey");
		Objects.requireNonNull(sourceAccountId, "sourceAccountId");
		Objects.requireNonNull(destinationAccountNumber, "destinationAccountNumber");
		Objects.requireNonNull(amount, "amount");
		description = description == null || description.isBlank() ? null : description.strip();
	}

	/** The destination number is a customer's data: it never shows in a log. */
	@Override
	public String toString() {
		return "TransferCommand[source=" + sourceAccountId + ", amount=" + amount + "]";
	}

}

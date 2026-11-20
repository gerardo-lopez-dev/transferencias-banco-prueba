package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;
import java.util.UUID;

/**
 * What the customer wants priced. {@code customerId} comes from the token, never from the request body. The amount
 * stays as text until the currency of the source account is known.
 */
public record QuoteTransferCommand(UUID customerId, UUID sourceAccountId, String destinationAccountNumber,
		String amount) {

	public QuoteTransferCommand {
		Objects.requireNonNull(customerId, "customerId");
		Objects.requireNonNull(sourceAccountId, "sourceAccountId");
		Objects.requireNonNull(destinationAccountNumber, "destinationAccountNumber");
		Objects.requireNonNull(amount, "amount");
	}

	/** The destination number is a customer's data: it never shows in a log. */
	@Override
	public String toString() {
		return "QuoteTransferCommand[source=" + sourceAccountId + ", amount=" + amount + "]";
	}

}

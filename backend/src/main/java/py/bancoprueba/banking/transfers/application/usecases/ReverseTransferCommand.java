package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;
import java.util.UUID;

/**
 * What the operator asks for. {@code operator} is the username of the token, never of the request body.
 *
 * @param reason free text of the operator, or {@code null}; it is kept with the transfer and never audited
 */
public record ReverseTransferCommand(UUID transferId, String operator, String reason) {

	public ReverseTransferCommand {
		Objects.requireNonNull(transferId, "transferId");
		Objects.requireNonNull(operator, "operator");
	}

	/** The reason may hold personal data: it never shows in a log. */
	@Override
	public String toString() {
		return "ReverseTransferCommand[transferId=" + transferId + "]";
	}

}

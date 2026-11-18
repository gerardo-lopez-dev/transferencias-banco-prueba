package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;

/**
 * A transfer as the operator sees it: who made it (username only, never name or document) and whether it can be
 * reversed right now.
 *
 * @param customerUsername {@code null} if the customer has no user
 */
public record OperatorTransfer(TransferDetails details, String customerUsername, boolean reversible) {

	public OperatorTransfer {
		Objects.requireNonNull(details, "details");
	}

}

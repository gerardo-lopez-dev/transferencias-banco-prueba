package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;

import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * A transfer plus what it needs to be shown: the masked number of the source (the transfer only stores the id of the
 * account; the destination keeps its last 4 digits).
 */
public record TransferDetails(Transfer transfer, String sourceMaskedNumber) {

	public TransferDetails {
		Objects.requireNonNull(transfer, "transfer");
		Objects.requireNonNull(sourceMaskedNumber, "sourceMaskedNumber");
	}

}

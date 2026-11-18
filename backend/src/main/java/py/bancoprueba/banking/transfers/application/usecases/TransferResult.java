package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;

import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * How a transfer request ended. A repetition of an earlier request gets the same variant as the first time.
 * The controller maps them to 201, 422 with the transfer id, and 422 without it.
 */
public sealed interface TransferResult {

	/** The money moved (or this is the repetition of a request that moved it). */
	record Completed(Transfer transfer, String sourceMaskedNumber) implements TransferResult {

		public Completed {
			Objects.requireNonNull(transfer, "transfer");
			Objects.requireNonNull(sourceMaskedNumber, "sourceMaskedNumber");
		}

	}

	/** A business rule stopped it: the transfer is recorded as {@code RECHAZADA} with its reason. */
	record Rejected(Transfer transfer) implements TransferResult {

		public Rejected {
			Objects.requireNonNull(transfer, "transfer");
			Objects.requireNonNull(transfer.rejectionReason(), "rejectionReason");
		}

	}

	/** The idempotency key was already used by this customer with a different body. Nothing was recorded. */
	record KeyReused() implements TransferResult {
	}

}

package py.bancoprueba.banking.transfers.domain.entity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferException;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferTransitionException;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/**
 * A transfer request and its state machine (D3): it is born {@code PENDIENTE} and ends {@code COMPLETADA} or
 * {@code RECHAZADA} (with a reason). {@code REVERSADA} arrives with RFC-006. Immutable: each transition returns a
 * new transfer, and any other transition throws.
 *
 * @param destinationAccountId {@code null} when the destination does not exist (the transfer is then rejected)
 * @param destinationLast4     last 4 digits of the number the customer typed, to show {@code ****1234}
 * @param description          what the customer wrote, or {@code null}
 * @param rejectionReason      present exactly when the status is {@code RECHAZADA}
 * @param completedAt          present exactly when the status is {@code COMPLETADA} or {@code REVERSADA}
 */
public record Transfer(UUID id, UUID customerId, UUID sourceAccountId, UUID destinationAccountId,
		String destinationLast4, Money amount, String description, TransferStatus status,
		RejectionReason rejectionReason, Instant createdAt, Instant completedAt) {

	public Transfer {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(customerId, "customerId");
		Objects.requireNonNull(sourceAccountId, "sourceAccountId");
		Objects.requireNonNull(destinationLast4, "destinationLast4");
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(status, "status");
		Objects.requireNonNull(createdAt, "createdAt");
		if (!destinationLast4.matches("\\d{4}")) {
			throw new InvalidTransferException("destinationLast4 must be 4 digits");
		}
		if (amount.isZero()) {
			throw new InvalidTransferException("The amount of a transfer must be greater than zero");
		}
		if ((status == TransferStatus.RECHAZADA) != (rejectionReason != null)) {
			throw new InvalidTransferException("Only a RECHAZADA transfer has a rejection reason, and it always has one");
		}
		boolean needsCompletion = status == TransferStatus.COMPLETADA || status == TransferStatus.REVERSADA;
		if (needsCompletion != (completedAt != null)) {
			throw new InvalidTransferException("Only a COMPLETADA or REVERSADA transfer has a completion date");
		}
	}

	/** A new transfer waiting to be processed. */
	public static Transfer pending(UUID id, UUID customerId, UUID sourceAccountId, UUID destinationAccountId,
			String destinationLast4, Money amount, String description, Instant createdAt) {
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.PENDIENTE, null, createdAt, null);
	}

	/** {@code PENDIENTE} to {@code COMPLETADA}. */
	public Transfer complete(Instant completedAt) {
		requirePending(TransferStatus.COMPLETADA);
		Objects.requireNonNull(completedAt, "completedAt");
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.COMPLETADA, null, createdAt, completedAt);
	}

	/** {@code PENDIENTE} to {@code RECHAZADA}, with the rule that stopped it. */
	public Transfer reject(RejectionReason reason) {
		requirePending(TransferStatus.RECHAZADA);
		Objects.requireNonNull(reason, "reason");
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.RECHAZADA, reason, createdAt, null);
	}

	private void requirePending(TransferStatus target) {
		if (status != TransferStatus.PENDIENTE) {
			throw new InvalidTransferTransitionException(status, target);
		}
	}

}

package py.bancoprueba.banking.transfers.domain.entity;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferException;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferTransitionException;
import py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException;
import py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotReversibleException;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/**
 * A transfer request and its state machine (D3): it is born {@code PENDIENTE} and ends {@code COMPLETADA} or
 * {@code RECHAZADA} (with a reason). A {@code COMPLETADA} one can still be reversed once, by an operator, inside the
 * window (D3, RFC-006): it becomes {@code REVERSADA} and keeps its {@code completedAt}. Immutable: each transition
 * returns a new transfer, and any other transition throws.
 *
 * @param destinationAccountId {@code null} when the destination does not exist (the transfer is then rejected)
 * @param destinationLast4     last 4 digits of the number the customer typed, to show {@code ****1234}
 * @param description          what the customer wrote, or {@code null}
 * @param rejectionReason      present exactly when the status is {@code RECHAZADA}
 * @param completedAt          present exactly when the status is {@code COMPLETADA} or {@code REVERSADA}
 * @param reversedAt           present exactly when the status is {@code REVERSADA}
 * @param reversedBy           username of the operator; present exactly when the status is {@code REVERSADA}
 * @param reversalReason       free text the operator wrote, or {@code null}; only for a {@code REVERSADA} transfer
 * @param conversion           how the amount was converted, or {@code null} when both accounts share the currency;
 *                             only for a {@code COMPLETADA} or {@code REVERSADA} transfer, in another currency, above zero
 */
public record Transfer(UUID id, UUID customerId, UUID sourceAccountId, UUID destinationAccountId,
		String destinationLast4, Money amount, String description, TransferStatus status,
		RejectionReason rejectionReason, Instant createdAt, Instant completedAt, Instant reversedAt,
		String reversedBy, String reversalReason, Conversion conversion) {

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
		boolean reversed = status == TransferStatus.REVERSADA;
		if (reversed != (reversedAt != null) || reversed != (reversedBy != null)) {
			throw new InvalidTransferException("Only a REVERSADA transfer has a reversal date and operator, and it always has them");
		}
		if (!reversed && reversalReason != null) {
			throw new InvalidTransferException("Only a REVERSADA transfer has a reversal reason");
		}
		if (reversalReason != null && reversalReason.length() > MAX_REASON) {
			throw new InvalidTransferException("The reversal reason has at most " + MAX_REASON + " characters");
		}
		if (conversion != null) {
			if (!needsCompletion) {
				throw new InvalidTransferException("Only a COMPLETADA or REVERSADA transfer has a conversion");
			}
			if (conversion.credited().currency() == amount.currency()) {
				throw new InvalidTransferException("A conversion must be in another currency than the amount");
			}
			if (conversion.credited().isZero()) {
				throw new InvalidTransferException("The credited amount of a conversion must be greater than zero");
			}
		}
	}

	public static final int MAX_REASON = 140;

	/** A new transfer waiting to be processed. */
	public static Transfer pending(UUID id, UUID customerId, UUID sourceAccountId, UUID destinationAccountId,
			String destinationLast4, Money amount, String description, Instant createdAt) {
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.PENDIENTE, null, createdAt, null, null, null, null, null);
	}

	/** {@code PENDIENTE} to {@code COMPLETADA} in the same currency (no conversion). */
	public Transfer complete(Instant completedAt) {
		return complete(completedAt, null);
	}

	/** {@code PENDIENTE} to {@code COMPLETADA}; {@code conversion} is {@code null} when the currency is the same. */
	public Transfer complete(Instant completedAt, Conversion conversion) {
		requirePending(TransferStatus.COMPLETADA);
		Objects.requireNonNull(completedAt, "completedAt");
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.COMPLETADA, null, createdAt, completedAt, null, null, null, conversion);
	}

	/** {@code PENDIENTE} to {@code RECHAZADA}, with the rule that stopped it. */
	public Transfer reject(RejectionReason reason) {
		requirePending(TransferStatus.RECHAZADA);
		Objects.requireNonNull(reason, "reason");
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.RECHAZADA, reason, createdAt, null, null, null, null, null);
	}

	/**
	 * {@code COMPLETADA} to {@code REVERSADA}, by an operator (D3). The window is inclusive: exactly {@code window}
	 * after the completion it is still allowed. {@code completedAt} stays as it was.
	 *
	 * @param reason what the operator wrote; blank becomes {@code null}
	 * @throws TransferAlreadyReversedException if it is already {@code REVERSADA}
	 * @throws TransferNotReversibleException   if it is {@code PENDIENTE} or {@code RECHAZADA}
	 * @throws ReversalWindowExpiredException   if more than {@code window} has passed since {@code completedAt}
	 */
	public Transfer reverse(Instant now, String operator, String reason, Duration window) {
		Objects.requireNonNull(now, "now");
		Objects.requireNonNull(window, "window");
		if (operator == null || operator.isBlank()) {
			throw new InvalidTransferException("A reversal needs the operator who asked for it");
		}
		switch (status) {
			case REVERSADA -> throw new TransferAlreadyReversedException();
			case PENDIENTE, RECHAZADA -> throw new TransferNotReversibleException(status);
			case COMPLETADA -> {
				// fall through to the window check
			}
		}
		if (!isInsideWindow(now, window)) {
			throw new ReversalWindowExpiredException();
		}
		String cleanReason = reason == null || reason.isBlank() ? null : reason.strip();
		return new Transfer(id, customerId, sourceAccountId, destinationAccountId, destinationLast4, amount,
				description, TransferStatus.REVERSADA, null, createdAt, completedAt, now, operator, cleanReason, conversion);
	}

	/** What the destination account receives: the converted amount, or {@code amount} when there is no conversion. */
	public Money credited() {
		return conversion == null ? amount : conversion.credited();
	}

	/** True for a {@code COMPLETADA} transfer that {@link #reverse} would accept right now. */
	public boolean isReversibleAt(Instant now, Duration window) {
		return status == TransferStatus.COMPLETADA && isInsideWindow(now, window);
	}

	private boolean isInsideWindow(Instant now, Duration window) {
		return Duration.between(completedAt, now).compareTo(window) <= 0;
	}

	private void requirePending(TransferStatus target) {
		if (status != TransferStatus.PENDIENTE) {
			throw new InvalidTransferTransitionException(status, target);
		}
	}

}

package py.bancoprueba.banking.transfers.application.ports.input;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PostingResult;
import py.bancoprueba.banking.transfers.application.ports.output.BusinessDayOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.DailyUsageOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferMetricsOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.ReversalInsufficientFundsException;
import py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException;
import py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotReversibleException;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;

/**
 * The reversal of a transfer (D4), in ONE transaction. The locks are taken in one fixed order, always the same:
 * the transfer row, then the daily usage, then the two accounts by ascending id (inside {@code PostTransferUseCase}).
 * A new transfer takes daily usage and accounts but never an existing transfer row, so no flow waits in a cycle.
 * Two reversals of the same transfer meet at the first lock: the second one waits, reads {@code REVERSADA} and is
 * refused (409), so the money returns once.
 * <p>
 * A refusal makes the transaction roll back (nothing was written that must stay), so its audit event
 * ({@code REVERSAL_REJECTED}) is written in its own transaction before the exception goes up.
 */
@Service
public class TransferReversal implements ReverseTransferUseCase {

	private final TransferOutputPort transfers;

	private final DailyUsageOutputPort dailyUsage;

	private final BusinessDayOutputPort businessDay;

	private final PostTransferUseCase postTransfer;

	private final TransferAuditOutputPort audit;

	private final OutboxOutputPort outbox;

	private final ReversalWindow window;

	private final Clock clock;

	private final TransferMetricsOutputPort metrics;

	TransferReversal(TransferOutputPort transfers, DailyUsageOutputPort dailyUsage, BusinessDayOutputPort businessDay,
			PostTransferUseCase postTransfer, TransferAuditOutputPort audit, OutboxOutputPort outbox,
			ReversalWindow window, Clock clock, TransferMetricsOutputPort metrics) {
		this.transfers = transfers;
		this.dailyUsage = dailyUsage;
		this.businessDay = businessDay;
		this.postTransfer = postTransfer;
		this.audit = audit;
		this.outbox = outbox;
		this.window = window;
		this.clock = clock;
		this.metrics = metrics;
	}

	@Override
	@Transactional
	public TransferDetails reverse(ReverseTransferCommand command) {
		// 1st lock: the transfer row. A second reversal of the same transfer waits here.
		Transfer transfer = transfers.lockById(command.transferId()).orElseThrow(TransferNotFoundException::new);

		// The rules of the state machine and the window; no money is touched yet.
		Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
		Transfer reversed;
		try {
			reversed = transfer.reverse(now, command.operator(), command.reason(), window.value());
		}
		catch (TransferAlreadyReversedException e) {
			throw refused(transfer.id(), "TRANSFER_ALREADY_REVERSED", e);
		}
		catch (TransferNotReversibleException e) {
			throw refused(transfer.id(), "TRANSFER_NOT_REVERSIBLE", e);
		}
		catch (ReversalWindowExpiredException e) {
			throw refused(transfer.id(), "REVERSAL_WINDOW_EXPIRED", e);
		}

		// 2nd lock: the daily usage of the day in which the transfer was completed (not today).
		Money amount = transfer.amount();
		LocalDate completedDay = businessDay.dayOf(transfer.completedAt());
		dailyUsage.lockForUpdate(transfer.customerId(), amount.currency(), completedDay);

		// 3rd and 4th locks: the two accounts. The money goes back from the destination to the source.
		PostingResult posting;
		try {
			posting = postTransfer.postReversal(transfer.sourceAccountId(), transfer.destinationAccountId(), amount,
					transfer.credited(), transfer.id());
		}
		catch (InsufficientFundsException e) {
			throw refused(transfer.id(), "REVERSAL_INSUFFICIENT_FUNDS", new ReversalInsufficientFundsException());
		}

		dailyUsage.subtract(transfer.customerId(), amount.currency(), completedDay, amount);
		transfers.update(reversed);
		// The outbox event is part of the same transaction: a rollback takes it away with the money.
		// The posting of a reversal runs backwards: its "source" (debited) is the transfer's destination.
		outbox.append(OutboxEvent.transferReversed(UUID.randomUUID(), reversed, posting.destination().number().masked(),
				posting.source().number().masked()));
		audit.reversed(reversed);
		// The adapter counts it after the commit, so a rollback is not counted.
		metrics.reversed();
		return new TransferDetails(reversed, posting.destination().number().masked());
	}

	/** Audits the refusal in its own transaction and gives back the exception to throw (which rolls the reversal back). */
	private RuntimeException refused(UUID transferId, String code, RuntimeException cause) {
		audit.reversalRejected(transferId, code);
		return cause;
	}

}

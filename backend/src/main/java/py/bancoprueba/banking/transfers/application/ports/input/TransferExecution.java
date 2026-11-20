package py.bancoprueba.banking.transfers.application.ports.input;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.usecases.FindAccountByNumberUseCase;
import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.application.ports.output.BusinessDayOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.DailyUsageOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.IdempotencyOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.IdempotencyOutputPort.InsertResult;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.IdempotencyRecord;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.DailyLimit;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.RequestFingerprint;

/**
 * The transactional core of a transfer (D4). One transaction holds the transfer, the idempotency key, the daily
 * usage, the debit, the credit, the two ledger entries and the audit event: all of it commits, or none of it does.
 * The outbox event of a completed transfer (RFC-008) is written here too. A business rejection COMMITS too (the {@code RECHAZADA} transfer, its key and its audit event are the record of it).
 * <p>
 * Locks are taken in one fixed order: daily usage first, then the two accounts by ascending id (inside
 * {@code PostTransferUseCase}). Everybody waits in the same order, so there is no cycle and no deadlock.
 */
@Service
public class TransferExecution {

	private final GetCustomerAccountUseCase accounts;

	private final FindAccountByNumberUseCase destinations;

	private final PostTransferUseCase postTransfer;

	private final TransferOutputPort transfers;

	private final IdempotencyOutputPort idempotency;

	private final DailyUsageOutputPort dailyUsage;

	private final BusinessDayOutputPort businessDay;

	private final TransferAuditOutputPort audit;

	private final OutboxOutputPort outbox;

	private final DailyLimit dailyLimit;

	private final Clock clock;

	public TransferExecution(GetCustomerAccountUseCase accounts, FindAccountByNumberUseCase destinations,
			PostTransferUseCase postTransfer, TransferOutputPort transfers, IdempotencyOutputPort idempotency,
			DailyUsageOutputPort dailyUsage, BusinessDayOutputPort businessDay, TransferAuditOutputPort audit,
			OutboxOutputPort outbox, DailyLimit dailyLimit, Clock clock) {
		this.accounts = accounts;
		this.destinations = destinations;
		this.postTransfer = postTransfer;
		this.transfers = transfers;
		this.idempotency = idempotency;
		this.dailyUsage = dailyUsage;
		this.businessDay = businessDay;
		this.audit = audit;
		this.outbox = outbox;
		this.dailyLimit = dailyLimit;
		this.clock = clock;
	}

	/** What a repetition needs to answer: who asked, with which key, which body and which source (masked). */
	public record Request(UUID customerId, IdempotencyKey key, RequestFingerprint fingerprint,
			String sourceMaskedNumber) {

		public Request {
			Objects.requireNonNull(customerId, "customerId");
			Objects.requireNonNull(key, "key");
			Objects.requireNonNull(fingerprint, "fingerprint");
			Objects.requireNonNull(sourceMaskedNumber, "sourceMaskedNumber");
		}

	}

	/**
	 * The result of {@link #execute} and whether this very request produced it ({@code fresh}) or it only repeats
	 * what an earlier request with the same key left. Metrics count only fresh outcomes.
	 */
	public record Outcome(TransferResult result, boolean fresh) {

		public Outcome {
			Objects.requireNonNull(result, "result");
		}

	}

	@Transactional
	public Outcome execute(TransferCommand command) {
		// (a) the source must be the customer's own: another customer's or a missing one is a 404 (audited, nothing recorded)
		Account source = accounts.get(command.customerId(), command.sourceAccountId());
		Currency currency = source.balance().currency();
		// (b) a bad amount is a 400 and nothing is written
		Money amount = parseAmount(command.amount(), currency);
		AccountNumber destinationNumber = new AccountNumber(command.destinationAccountNumber());
		// (c) the canonical body, to tell a retry from a reuse of the key
		Request request = new Request(command.customerId(), command.idempotencyKey(),
				RequestFingerprint.of(command.sourceAccountId(), destinationNumber.value(), amount,
						command.description()),
				source.number().masked());

		// (d) fast path: the key was already used and committed
		Optional<IdempotencyRecord> existing = idempotency.find(command.customerId(), command.idempotencyKey());
		if (existing.isPresent()) {
			return new Outcome(answer(existing.get(), request), false);
		}

		// (e) the transfer is born PENDIENTE
		Instant now = now();
		Optional<AccountSummary> destination = destinations.find(destinationNumber);
		Transfer pending = Transfer.pending(UUID.randomUUID(), command.customerId(), source.id(),
				destination.map(AccountSummary::id).orElse(null), last4(destinationNumber), amount,
				command.description(), now);
		transfers.insert(pending);

		// (f) two requests with the same key at the same time: the second one waits here for the first one's
		// commit, then gets AlreadyExists. Its transaction is thrown away and LedgerSentinel answers from the first.
		InsertResult inserted = idempotency.insert(new IdempotencyRecord(command.customerId(),
				command.idempotencyKey(), request.fingerprint(), pending.id(), now));
		if (inserted instanceof InsertResult.AlreadyExists) {
			throw new DuplicateIdempotencyKeyException(request);
		}

		// (g) the rules that need no lock
		Optional<RejectionReason> broken = firstBrokenRule(source, destination, currency);
		if (broken.isPresent()) {
			return new Outcome(reject(pending, broken.get()), true);
		}

		// (h) the daily limit: this row is the first lock, it serializes all the transfers of the customer
		LocalDate today = businessDay.today();
		Money usedToday = dailyUsage.lockForUpdate(command.customerId(), currency, today);
		if (!dailyLimit.allows(usedToday, amount)) {
			return new Outcome(reject(pending, RejectionReason.DAILY_LIMIT_EXCEEDED), true);
		}

		// (i) the money moves (accounts locks both rows in ascending id order); no funds is a rejection, not a rollback
		try {
			postTransfer.post(source.id(), destination.orElseThrow().id(), amount, amount, pending.id(),
					command.description());
		}
		catch (InsufficientFundsException e) {
			return new Outcome(reject(pending, RejectionReason.INSUFFICIENT_FUNDS), true);
		}

		// (j) the day's total and the final state
		dailyUsage.add(command.customerId(), currency, today, amount);
		Transfer completed = pending.complete(now());
		transfers.update(completed);

		// (k) the outbox event and the audit event are part of the same transaction: no debit without its event
		outbox.append(OutboxEvent.transferCompleted(UUID.randomUUID(), completed, request.sourceMaskedNumber(),
				destination.orElseThrow().number().masked()));
		audit.completed(completed);
		return new Outcome(new TransferResult.Completed(completed, request.sourceMaskedNumber()), true);
	}

	/** Answers a duplicate request from what the first one committed. Runs in its own new read-only transaction. */
	@Transactional(readOnly = true)
	public TransferResult replay(Request request) {
		IdempotencyRecord record = idempotency.find(request.customerId(), request.key())
			.orElseThrow(() -> new IllegalStateException("The idempotency key reported as used was not found"));
		return answer(record, request);
	}

	/** The same body gets the same answer as the first time; another body is a reuse of the key. Writes nothing. */
	private TransferResult answer(IdempotencyRecord record, Request request) {
		if (!record.matches(request.fingerprint())) {
			return new TransferResult.KeyReused();
		}
		Transfer transfer = transfers.findById(record.transferId())
			.orElseThrow(() -> new IllegalStateException("The transfer of an idempotency key does not exist"));
		return switch (transfer.status()) {
			case COMPLETADA, REVERSADA -> new TransferResult.Completed(transfer, request.sourceMaskedNumber());
			case RECHAZADA -> new TransferResult.Rejected(transfer);
			case PENDIENTE -> throw new IllegalStateException("A committed transfer cannot be PENDIENTE");
		};
	}

	private Optional<RejectionReason> firstBrokenRule(Account source, Optional<AccountSummary> destination,
			Currency currency) {
		if (destination.isEmpty()) {
			return Optional.of(RejectionReason.DESTINATION_NOT_FOUND);
		}
		AccountSummary target = destination.get();
		if (target.id().equals(source.id())) {
			return Optional.of(RejectionReason.SAME_ACCOUNT);
		}
		if (!target.isActive()) {
			return Optional.of(RejectionReason.DESTINATION_INACTIVE);
		}
		if (target.currency() != currency) {
			return Optional.of(RejectionReason.CURRENCY_MISMATCH);
		}
		if (source.status() != AccountStatus.ACTIVE) {
			return Optional.of(RejectionReason.SOURCE_INACTIVE);
		}
		return Optional.empty();
	}

	/** Records the rejection (state, key and audit event are committed), without moving money or adding to the limit. */
	private TransferResult reject(Transfer pending, RejectionReason reason) {
		Transfer rejected = pending.reject(reason);
		transfers.update(rejected);
		audit.rejected(rejected);
		return new TransferResult.Rejected(rejected);
	}

	private static Money parseAmount(String text, Currency currency) {
		Money amount;
		try {
			amount = new Money(new BigDecimal(text), currency);
		}
		catch (NumberFormatException e) {
			throw new InvalidMoneyException("The amount is not a number");
		}
		if (amount.isZero()) {
			throw new InvalidMoneyException("The amount must be greater than zero");
		}
		return amount;
	}

	private static String last4(AccountNumber number) {
		String value = number.value();
		return value.substring(value.length() - 4);
	}

	/** The database keeps milliseconds: truncating here makes the answer of a repetition identical to the first one. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MILLIS);
	}

}

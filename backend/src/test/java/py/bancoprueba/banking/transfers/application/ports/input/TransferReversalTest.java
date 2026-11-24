package py.bancoprueba.banking.transfers.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.EntryType;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PostingResult;
import org.mockito.ArgumentCaptor;

import py.bancoprueba.banking.shared.events.TransferEventType;
import py.bancoprueba.banking.support.RecordingTransferMetrics;
import py.bancoprueba.banking.transfers.application.ports.output.BusinessDayOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.DailyUsageOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.ReversalInsufficientFundsException;
import py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException;
import py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotReversibleException;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/** Every path of D4 against fake ports: no Spring, no database. */
class TransferReversalTest {

	private static final UUID CUSTOMER = UUID.randomUUID();

	private static final UUID SOURCE_ID = UUID.randomUUID();

	private static final UUID DESTINATION_ID = UUID.randomUUID();

	private static final Instant COMPLETED = Instant.parse("2026-11-18T02:30:00.000Z");

	/** 02:30 UTC is still the 17th in Paraguay (UTC-3): the day of the limit is the day of completion. */
	private static final LocalDate COMPLETED_DAY = LocalDate.of(2026, 11, 17);

	private static final Duration WINDOW = Duration.ofHours(24);

	private final List<String> calls = new ArrayList<>();

	private final FakeTransfers transfers = new FakeTransfers(calls);

	private final FakeDailyUsage dailyUsage = new FakeDailyUsage(calls);

	private final PostTransferUseCase postTransfer = mock(PostTransferUseCase.class);

	private final RecordingTransferMetrics metrics = new RecordingTransferMetrics();

	private final TransferAuditOutputPort audit = mock(TransferAuditOutputPort.class);

	private final OutboxOutputPort outbox = mock(OutboxOutputPort.class);

	private final BusinessDayOutputPort businessDay = mock(BusinessDayOutputPort.class);

	private Transfer completed;

	@BeforeEach
	void setUp() {
		completed = Transfer.pending(UUID.randomUUID(), CUSTOMER, SOURCE_ID, DESTINATION_ID, "4321", pyg("1500000"),
				"Alquiler", COMPLETED.minusSeconds(1)).complete(COMPLETED);
		transfers.insert(completed);
		when(businessDay.dayOf(COMPLETED)).thenReturn(COMPLETED_DAY);
		when(businessDay.today()).thenReturn(LocalDate.of(2026, 11, 18));
	}

	private TransferReversal reversalAt(Instant now) {
		return new TransferReversal(transfers, dailyUsage, businessDay, postTransfer, audit, outbox, new ReversalWindow(WINDOW),
				Clock.fixed(now, ZoneOffset.UTC), metrics);
	}

	private ReverseTransferCommand command(UUID id) {
		return new ReverseTransferCommand(id, "operador1", "Error del cliente");
	}

	private void postingWorks() {
		Account destination = account(DESTINATION_ID, "2000004321", "0");
		Account source = account(SOURCE_ID, "1000001234", "1500000");
		LedgerEntry debit = entry(DESTINATION_ID, EntryType.DEBIT, "0");
		LedgerEntry credit = entry(SOURCE_ID, EntryType.CREDIT, "1500000");
		when(postTransfer.postReversal(SOURCE_ID, DESTINATION_ID, pyg("1500000"), pyg("1500000"), completed.id()))
			.thenAnswer(invocation -> {
				calls.add("post");
				return new PostingResult(destination, source, debit, credit);
			});
	}

	// ---- success

	@Test
	void aReversalLocksInTheFixedOrderMovesTheMoneyAndRecordsEverything() {
		postingWorks();
		Instant now = COMPLETED.plus(Duration.ofHours(5));

		TransferDetails result = reversalAt(now).reverse(command(completed.id()));

		Transfer reversed = result.transfer();
		assertThat(reversed.status()).isEqualTo(TransferStatus.REVERSADA);
		assertThat(reversed.reversedAt()).isEqualTo(now);
		assertThat(reversed.reversedBy()).isEqualTo("operador1");
		assertThat(reversed.reversalReason()).isEqualTo("Error del cliente");
		assertThat(reversed.completedAt()).isEqualTo(COMPLETED);
		assertThat(result.sourceMaskedNumber()).isEqualTo("****1234");
		// transfer row -> daily usage -> accounts -> subtract -> update
		assertThat(calls).containsExactly("lockTransfer", "lockUsage", "post", "subtract", "update");
		assertThat(transfers.stored(completed.id())).isEqualTo(reversed);
		verify(audit).reversed(reversed);
		verify(audit, never()).reversalRejected(any(), anyString());
		assertThat(metrics.events).containsExactly("reversed");
	}

	@Test
	void aReversalAppendsOneReversedEventWithTheNumbersOfTheOriginalTransfer() {
		postingWorks();

		reversalAt(COMPLETED.plus(Duration.ofHours(5))).reverse(command(completed.id()));

		ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
		verify(outbox, times(1)).append(captor.capture());
		OutboxEvent event = captor.getValue();
		assertThat(event.message().type()).isEqualTo(TransferEventType.TRANSFER_REVERSED);
		assertThat(event.aggregateId()).isEqualTo(completed.id());
		assertThat(event.message().sourceMaskedNumber()).isEqualTo("****1234");
		assertThat(event.message().destinationMaskedNumber()).isEqualTo("****4321");
		assertThat(event.message().sourceAccountId()).isEqualTo(SOURCE_ID);
		assertThat(event.message().destinationAccountId()).isEqualTo(DESTINATION_ID);
	}

	@Test
	void aRefusedReversalAppendsNoEvent() {
		assertThatThrownBy(() -> reversalAt(COMPLETED.plus(WINDOW).plusSeconds(1)).reverse(command(completed.id())))
			.isInstanceOf(ReversalWindowExpiredException.class);

		verify(outbox, never()).append(any());
	}

	@Test
	void theLimitIsReturnedToTheDayInWhichTheTransferWasCompletedNotToday() {
		postingWorks();

		reversalAt(COMPLETED.plus(Duration.ofHours(5))).reverse(command(completed.id()));

		assertThat(dailyUsage.lockedDay).isEqualTo(COMPLETED_DAY);
		assertThat(dailyUsage.subtractedDay).isEqualTo(COMPLETED_DAY);
		assertThat(dailyUsage.subtracted).isEqualTo(pyg("1500000"));
		assertThat(dailyUsage.customer).isEqualTo(CUSTOMER);
	}

	@Test
	void exactlyAtTheEndOfTheWindowItIsStillReversed() {
		postingWorks();

		TransferDetails result = reversalAt(COMPLETED.plus(WINDOW)).reverse(command(completed.id()));

		assertThat(result.transfer().status()).isEqualTo(TransferStatus.REVERSADA);
	}

	@Test
	void aBlankReasonIsKeptAsNothing() {
		postingWorks();

		TransferDetails result = reversalAt(COMPLETED.plusSeconds(60))
			.reverse(new ReverseTransferCommand(completed.id(), "operador1", "  "));

		assertThat(result.transfer().reversalReason()).isNull();
	}

	// ---- refusals: audited, nothing moves

	@Test
	void oneSecondAfterTheWindowIsRefusedAndAudited() {
		TransferReversal reversal = reversalAt(COMPLETED.plus(WINDOW).plusSeconds(1));

		assertThatThrownBy(() -> reversal.reverse(command(completed.id())))
			.isInstanceOf(ReversalWindowExpiredException.class);

		assertNothingChanged("REVERSAL_WINDOW_EXPIRED");
	}

	@Test
	void anAlreadyReversedTransferIsAConflictAndAudited() {
		Transfer reversed = completed.reverse(COMPLETED.plusSeconds(10), "operador2", null, WINDOW);
		transfers.insert(reversed);
		calls.clear();

		assertThatThrownBy(() -> reversalAt(COMPLETED.plusSeconds(20)).reverse(command(completed.id())))
			.isInstanceOf(TransferAlreadyReversedException.class);

		assertNothingChanged("TRANSFER_ALREADY_REVERSED");
		assertThat(transfers.stored(completed.id())).isEqualTo(reversed);
	}

	@Test
	void aRejectedOrPendingTransferIsNotReversible() {
		Transfer rejected = Transfer.pending(UUID.randomUUID(), CUSTOMER, SOURCE_ID, DESTINATION_ID, "4321",
				pyg("100"), null, COMPLETED).reject(RejectionReason.INSUFFICIENT_FUNDS);
		Transfer pending = Transfer.pending(UUID.randomUUID(), CUSTOMER, SOURCE_ID, DESTINATION_ID, "4321", pyg("100"),
				null, COMPLETED);
		transfers.insert(rejected);
		transfers.insert(pending);
		calls.clear();

		assertThatThrownBy(() -> reversalAt(COMPLETED.plusSeconds(20)).reverse(command(rejected.id())))
			.isInstanceOf(TransferNotReversibleException.class);
		assertThatThrownBy(() -> reversalAt(COMPLETED.plusSeconds(20)).reverse(command(pending.id())))
			.isInstanceOf(TransferNotReversibleException.class);

		verify(audit).reversalRejected(rejected.id(), "TRANSFER_NOT_REVERSIBLE");
		verify(audit).reversalRejected(pending.id(), "TRANSFER_NOT_REVERSIBLE");
		verifyNoInteractions(postTransfer);
		assertThat(dailyUsage.locked).isFalse();
		assertThat(calls).containsExactly("lockTransfer", "lockTransfer");
	}

	@Test
	void aDestinationWithoutTheMoneyRefusesTheReversalAndNothingIsWritten() {
		when(postTransfer.postReversal(SOURCE_ID, DESTINATION_ID, pyg("1500000"), pyg("1500000"), completed.id()))
			.thenAnswer(invocation -> {
				calls.add("post");
				throw new InsufficientFundsException();
			});

		assertThatThrownBy(() -> reversalAt(COMPLETED.plusSeconds(60)).reverse(command(completed.id())))
			.isInstanceOf(ReversalInsufficientFundsException.class);

		verify(audit).reversalRejected(completed.id(), "REVERSAL_INSUFFICIENT_FUNDS");
		verify(audit, never()).reversed(any());
		assertThat(metrics.events).isEmpty();
		assertThat(calls).containsExactly("lockTransfer", "lockUsage", "post");
		assertThat(transfers.stored(completed.id()).status()).isEqualTo(TransferStatus.COMPLETADA);
		assertThat(dailyUsage.subtracted).isNull();
	}

	@Test
	void aMissingTransferIsNotFoundAndNothingIsAudited() {
		assertThatThrownBy(() -> reversalAt(COMPLETED.plusSeconds(60)).reverse(command(UUID.randomUUID())))
			.isInstanceOf(TransferNotFoundException.class);

		verifyNoInteractions(audit, postTransfer);
		assertThat(dailyUsage.locked).isFalse();
	}

	@Test
	void anUnexpectedFailureWhileMovingTheMoneyPropagatesAndWritesNothing() {
		when(postTransfer.postReversal(any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));

		assertThatThrownBy(() -> reversalAt(COMPLETED.plusSeconds(60)).reverse(command(completed.id())))
			.isInstanceOf(IllegalStateException.class);

		verify(audit, never()).reversed(any());
		verify(audit, never()).reversalRejected(any(), anyString());
		assertThat(transfers.stored(completed.id()).status()).isEqualTo(TransferStatus.COMPLETADA);
	}

	@Test
	void theCommandNeverPrintsTheFreeTextReason() {
		assertThat(command(completed.id()).toString()).doesNotContain("Error del cliente");
	}

	private void assertNothingChanged(String code) {
		verify(audit).reversalRejected(completed.id(), code);
		verify(audit, never()).reversed(any());
		verifyNoInteractions(postTransfer);
		assertThat(dailyUsage.locked).isFalse();
		assertThat(dailyUsage.subtracted).isNull();
		assertThat(calls).containsExactly("lockTransfer");
	}

	// ---- helpers

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	private static Account account(UUID id, String number, String balance) {
		return new Account(id, UUID.randomUUID(), new AccountNumber(number), pyg(balance), AccountStatus.ACTIVE);
	}

	private static LedgerEntry entry(UUID account, EntryType type, String balanceAfter) {
		return new LedgerEntry(UUID.randomUUID(), account, type, pyg("1500000"), pyg(balanceAfter), "x", null,
				COMPLETED);
	}

	private static final class FakeTransfers implements TransferOutputPort {

		private final Map<UUID, Transfer> store = new HashMap<>();

		private final List<String> calls;

		FakeTransfers(List<String> calls) {
			this.calls = calls;
		}

		@Override
		public void insert(Transfer transfer) {
			store.put(transfer.id(), transfer);
		}

		@Override
		public void update(Transfer transfer) {
			calls.add("update");
			store.put(transfer.id(), transfer);
		}

		@Override
		public Optional<Transfer> findById(UUID id) {
			return Optional.ofNullable(store.get(id));
		}

		@Override
		public Optional<Transfer> lockById(UUID id) {
			calls.add("lockTransfer");
			return findById(id);
		}

		Transfer stored(UUID id) {
			return store.get(id);
		}

	}

	private static final class FakeDailyUsage implements DailyUsageOutputPort {

		private final List<String> calls;

		boolean locked;

		LocalDate lockedDay;

		UUID customer;

		Money subtracted;

		LocalDate subtractedDay;

		FakeDailyUsage(List<String> calls) {
			this.calls = calls;
		}

		@Override
		public Money lockForUpdate(UUID customerId, Currency currency, LocalDate businessDay) {
			calls.add("lockUsage");
			locked = true;
			lockedDay = businessDay;
			customer = customerId;
			return pyg("1500000");
		}

		@Override
		public void add(UUID customerId, Currency currency, LocalDate businessDay, Money amount) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void subtract(UUID customerId, Currency currency, LocalDate businessDay, Money amount) {
			calls.add("subtract");
			subtracted = amount;
			subtractedDay = businessDay;
		}

	}

}

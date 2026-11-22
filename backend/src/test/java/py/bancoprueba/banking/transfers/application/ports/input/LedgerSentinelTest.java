package py.bancoprueba.banking.transfers.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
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

import py.bancoprueba.banking.accounts.application.usecases.FindAccountByNumberUseCase;
import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidAccountNumberException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import org.mockito.ArgumentCaptor;

import py.bancoprueba.banking.shared.events.TransferEventType;
import py.bancoprueba.banking.support.RecordingTransferMetrics;
import py.bancoprueba.banking.transfers.application.ports.output.BusinessDayOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.DailyUsageOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.ExchangeRateOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.IdempotencyOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.IdempotencyRecord;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.DailyLimit;
import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.OutboxStatus;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/** Every path of D4 and D5, against fake ports: no Spring, no database. */
class LedgerSentinelTest {

	private static final UUID CUSTOMER = UUID.randomUUID();

	private static final UUID SOURCE_ID = UUID.randomUUID();

	private static final UUID DESTINATION_ID = UUID.randomUUID();

	private static final String DESTINATION_NUMBER = "2000004321";

	private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

	private static final Instant NOW = Instant.parse("2026-11-18T15:00:00.123456789Z");

	private final List<String> calls = new ArrayList<>();

	private final GetCustomerAccountUseCase accounts = mock(GetCustomerAccountUseCase.class);

	private final FindAccountByNumberUseCase destinations = mock(FindAccountByNumberUseCase.class);

	private final ExchangeRateOutputPort rates = mock(ExchangeRateOutputPort.class);

	private final PostTransferUseCase postTransfer = mock(PostTransferUseCase.class);

	private final TransferAuditOutputPort audit = mock(TransferAuditOutputPort.class);

	private final BusinessDayOutputPort businessDay = mock(BusinessDayOutputPort.class);

	private final OutboxOutputPort outbox = mock(OutboxOutputPort.class);

	private final FakeTransfers transfers = new FakeTransfers();

	private final FakeIdempotency idempotency = new FakeIdempotency();

	private final FakeDailyUsage dailyUsage = new FakeDailyUsage(calls);

	private final RecordingTransferMetrics metrics = new RecordingTransferMetrics();

	private LedgerSentinel sentinel;

	private Account source;

	@BeforeEach
	void setUp() {
		source = account(SOURCE_ID, CUSTOMER, "1000001234", "PYG", AccountStatus.ACTIVE);
		when(accounts.get(CUSTOMER, SOURCE_ID)).thenReturn(source);
		when(destinations.find(new AccountNumber(DESTINATION_NUMBER)))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.PYG, AccountStatus.ACTIVE)));
		when(businessDay.today()).thenReturn(TODAY);
		TransferExecution execution = new TransferExecution(accounts, new TransferQuoter(destinations, rates), postTransfer, transfers, idempotency,
				dailyUsage, businessDay, audit, outbox, new DailyLimit(pyg("20000000"), usd("3000.00")),
				Clock.fixed(NOW, ZoneOffset.UTC));
		sentinel = new LedgerSentinel(execution, metrics);
	}

	// ---- success

	@Test
	void successMovesTheMoneyInTheRightOrderAndCompletesTheTransfer() {
		TransferResult result = sentinel.transfer(command("1500000", "Alquiler"));

		TransferResult.Completed completed = (TransferResult.Completed) result;
		Transfer transfer = completed.transfer();
		assertThat(transfer.status()).isEqualTo(TransferStatus.COMPLETADA);
		assertThat(transfer.amount()).isEqualTo(pyg("1500000"));
		assertThat(transfer.destinationLast4()).isEqualTo("4321");
		assertThat(transfer.description()).isEqualTo("Alquiler");
		assertThat(completed.sourceMaskedNumber()).isEqualTo("****1234");
		assertThat(transfers.stored(transfer.id())).isEqualTo(transfer);
		assertThat(idempotency.size()).isEqualTo(1);
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("1500000"), pyg("1500000"), transfer.id(), "Alquiler");
		assertThat(calls).containsExactly("lock", "add");
		assertThat(dailyUsage.total()).isEqualTo(pyg("1500000"));
		verify(audit).completed(transfer);
		verify(audit, never()).rejected(any());
	}

	@Test
	void timesAreTruncatedToMillisecondsSoARepetitionReturnsTheSameInstants() {
		Transfer transfer = ((TransferResult.Completed) sentinel.transfer(command("100", null))).transfer();

		assertThat(transfer.createdAt()).isEqualTo(Instant.parse("2026-11-18T15:00:00.123Z"));
		assertThat(transfer.completedAt()).isEqualTo(Instant.parse("2026-11-18T15:00:00.123Z"));
	}

	@Test
	void theLockOfTheDayIsTakenBeforeTheAccountsAreTouched() {
		when(postTransfer.post(any(), any(), any(), any(), any(), any())).thenAnswer(invocation -> {
			calls.add("post");
			return null;
		});

		sentinel.transfer(command("100", null));

		assertThat(calls).containsExactly("lock", "post", "add");
	}

	// ---- 404 and 400: nothing is recorded

	@Test
	void foreignOrMissingSourceIsNotFoundAndNothingIsRecorded() {
		UUID foreign = UUID.randomUUID();
		when(accounts.get(CUSTOMER, foreign)).thenThrow(new AccountNotFoundException());
		TransferCommand command = new TransferCommand(CUSTOMER, key(), foreign, DESTINATION_NUMBER, "100", null);

		assertThatThrownBy(() -> sentinel.transfer(command)).isInstanceOf(AccountNotFoundException.class);

		assertNothingRecorded();
	}

	@Test
	void zeroAmountIsInvalidAndNothingIsRecorded() {
		assertThatThrownBy(() -> sentinel.transfer(command("0", null))).isInstanceOf(InvalidMoneyException.class);
		assertNothingRecorded();
	}

	@Test
	void decimalsInPygAreInvalid() {
		assertThatThrownBy(() -> sentinel.transfer(command("100.50", null))).isInstanceOf(InvalidMoneyException.class);
		assertNothingRecorded();
	}

	@Test
	void threeDecimalsInUsdAreInvalid() {
		when(accounts.get(CUSTOMER, SOURCE_ID)).thenReturn(account(SOURCE_ID, CUSTOMER, "1000005678", "USD", AccountStatus.ACTIVE));

		assertThatThrownBy(() -> sentinel.transfer(command("10.555", null))).isInstanceOf(InvalidMoneyException.class);
		assertNothingRecorded();
	}

	@Test
	void notANumberIsInvalid() {
		assertThatThrownBy(() -> sentinel.transfer(command("abc", null))).isInstanceOf(InvalidMoneyException.class);
		assertNothingRecorded();
	}

	@Test
	void malformedDestinationNumberIsInvalidAndNothingIsRecorded() {
		TransferCommand command = new TransferCommand(CUSTOMER, key(), SOURCE_ID, "123", "100", null);

		assertThatThrownBy(() -> sentinel.transfer(command)).isInstanceOf(InvalidAccountNumberException.class);
		assertNothingRecorded();
	}

	// ---- rejections: recorded as RECHAZADA, no money, no limit

	@Test
	void destinationNotFoundIsRejectedAndRecordedWithoutDestinationId() {
		when(destinations.find(any())).thenReturn(Optional.empty());

		Transfer transfer = rejected(sentinel.transfer(command("100", null)), RejectionReason.DESTINATION_NOT_FOUND);

		assertThat(transfer.destinationAccountId()).isNull();
		assertRejectedWithoutMovingMoney(transfer);
	}

	@Test
	void sameAccountIsRejected() {
		when(destinations.find(any())).thenReturn(Optional.of(summary(SOURCE_ID, "1000001234", Currency.PYG, AccountStatus.ACTIVE)));

		assertRejectedWithoutMovingMoney(rejected(sentinel.transfer(command("100", null)), RejectionReason.SAME_ACCOUNT));
	}

	@Test
	void inactiveDestinationIsRejected() {
		when(destinations.find(any()))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.PYG, AccountStatus.INACTIVE)));

		assertRejectedWithoutMovingMoney(
				rejected(sentinel.transfer(command("100", null)), RejectionReason.DESTINATION_INACTIVE));
	}

	@Test
	void otherCurrencyWithoutARateIsRejectedAsUnavailable() {
		when(destinations.find(any()))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.USD, AccountStatus.ACTIVE)));
		when(rates.currentAt(any())).thenReturn(Optional.empty());

		assertRejectedWithoutMovingMoney(
				rejected(sentinel.transfer(command("100000", null)), RejectionReason.EXCHANGE_RATE_UNAVAILABLE));
	}

	@Test
	void otherCurrencyAmountThatRoundsToZeroIsRejectedAsTooSmall() {
		when(destinations.find(any()))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.USD, AccountStatus.ACTIVE)));
		when(rates.currentAt(any())).thenReturn(Optional.of(rate()));

		assertRejectedWithoutMovingMoney(
				rejected(sentinel.transfer(command("1", null)), RejectionReason.AMOUNT_TOO_SMALL));
	}

	@Test
	void otherCurrencyDebitsTheAmountCreditsTheConvertedOneAndStoresTheConversion() {
		when(destinations.find(any()))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.USD, AccountStatus.ACTIVE)));
		when(rates.currentAt(any())).thenReturn(Optional.of(rate()));

		Transfer transfer = ((TransferResult.Completed) sentinel.transfer(command("1500000", null))).transfer();

		assertThat(transfer.status()).isEqualTo(TransferStatus.COMPLETADA);
		assertThat(transfer.credited()).isEqualTo(usd("202.70"));
		assertThat(transfer.conversion().rate()).isEqualByComparingTo("7400");
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("1500000"), usd("202.70"), transfer.id(), null);
		// the daily limit counts in the currency of the source
		assertThat(dailyUsage.total()).isEqualTo(pyg("1500000"));
	}

	@Test
	void inactiveSourceIsRejected() {
		when(accounts.get(CUSTOMER, SOURCE_ID))
			.thenReturn(account(SOURCE_ID, CUSTOMER, "1000001234", "PYG", AccountStatus.INACTIVE));

		assertRejectedWithoutMovingMoney(
				rejected(sentinel.transfer(command("100", null)), RejectionReason.SOURCE_INACTIVE));
	}

	@Test
	void insufficientFundsIsRejectedAndDoesNotAddToTheLimit() {
		when(postTransfer.post(any(), any(), any(), any(), any(), any())).thenThrow(new InsufficientFundsException());

		Transfer transfer = rejected(sentinel.transfer(command("100", null)), RejectionReason.INSUFFICIENT_FUNDS);

		assertThat(transfers.stored(transfer.id()).status()).isEqualTo(TransferStatus.RECHAZADA);
		assertThat(calls).containsExactly("lock");
		assertThat(dailyUsage.total()).isEqualTo(pyg("0"));
		verify(audit).rejected(transfer);
		verify(audit, never()).completed(any());
	}

	// ---- daily limit

	@Test
	void exactlyTheLimitPasses() {
		dailyUsage.preload(pyg("15000000"));

		TransferResult result = sentinel.transfer(command("5000000", null));

		assertThat(result).isInstanceOf(TransferResult.Completed.class);
		assertThat(dailyUsage.total()).isEqualTo(pyg("20000000"));
	}

	@Test
	void oneMoreThanTheLimitIsRejected() {
		dailyUsage.preload(pyg("15000000"));

		Transfer transfer = rejected(sentinel.transfer(command("5000001", null)), RejectionReason.DAILY_LIMIT_EXCEEDED);

		assertThat(dailyUsage.total()).isEqualTo(pyg("15000000"));
		verifyNoInteractions(postTransfer);
		verify(audit).rejected(transfer);
	}

	@Test
	void theLimitOfEachCurrencyIsIndependent() {
		dailyUsage.preload(pyg("20000000"));
		when(accounts.get(CUSTOMER, SOURCE_ID)).thenReturn(account(SOURCE_ID, CUSTOMER, "1000005678", "USD", AccountStatus.ACTIVE));
		when(destinations.find(any()))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.USD, AccountStatus.ACTIVE)));

		TransferResult result = sentinel.transfer(command("100.00", null));

		assertThat(result).isInstanceOf(TransferResult.Completed.class);
	}

	@Test
	void theDailyLimitInDollarsHasItsOwnEdge() {
		when(accounts.get(CUSTOMER, SOURCE_ID)).thenReturn(account(SOURCE_ID, CUSTOMER, "1000005678", "USD", AccountStatus.ACTIVE));
		when(destinations.find(any()))
			.thenReturn(Optional.of(summary(DESTINATION_ID, DESTINATION_NUMBER, Currency.USD, AccountStatus.ACTIVE)));

		assertThat(sentinel.transfer(command("3000.00", null))).isInstanceOf(TransferResult.Completed.class);
		assertThat(sentinel.transfer(command("0.01", null))).isInstanceOf(TransferResult.Rejected.class);
	}

	// ---- idempotency (D5)

	@Test
	void sameRequestAgainReturnsTheSameCompletedTransferWithoutMovingMoneyAgain() {
		TransferCommand command = command("1500000", "Alquiler");
		TransferResult.Completed first = (TransferResult.Completed) sentinel.transfer(command);

		TransferResult second = sentinel.transfer(command);

		assertThat(second).isEqualTo(first);
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("1500000"), pyg("1500000"), first.transfer().id(), "Alquiler");
		verify(audit).completed(any());
		assertThat(dailyUsage.total()).isEqualTo(pyg("1500000"));
		assertThat(transfers.count()).isEqualTo(1);
	}

	@Test
	void sameAmountWrittenWithDecimalsIsTheSameRequest() {
		IdempotencyKey key = key();
		TransferResult.Completed first = (TransferResult.Completed) sentinel.transfer(command(key, "1500000", null));

		TransferResult second = sentinel.transfer(command(key, "1500000.00", null));

		assertThat(second).isInstanceOf(TransferResult.Completed.class);
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("1500000"), pyg("1500000"), first.transfer().id(), null);
	}

	@Test
	void repeatedRejectionReturnsTheSameRejectionAndTransferId() {
		when(postTransfer.post(any(), any(), any(), any(), any(), any())).thenThrow(new InsufficientFundsException());
		TransferCommand command = command("100", null);
		TransferResult.Rejected first = (TransferResult.Rejected) sentinel.transfer(command);

		TransferResult second = sentinel.transfer(command);

		assertThat(second).isEqualTo(first);
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("100"), pyg("100"), first.transfer().id(), null);
		verify(audit).rejected(any());
		assertThat(transfers.count()).isEqualTo(1);
	}

	@Test
	void sameKeyWithAnotherAmountIsReusedAndMovesNothing() {
		IdempotencyKey key = key();
		TransferResult.Completed first = (TransferResult.Completed) sentinel.transfer(command(key, "100", null));

		TransferResult second = sentinel.transfer(command(key, "200", null));

		assertThat(second).isInstanceOf(TransferResult.KeyReused.class);
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("100"), pyg("100"), first.transfer().id(), null);
		assertThat(transfers.count()).isEqualTo(1);
	}

	@Test
	void sameKeyWithAnotherDescriptionIsReused() {
		IdempotencyKey key = key();
		sentinel.transfer(command(key, "100", "uno"));

		assertThat(sentinel.transfer(command(key, "100", "dos"))).isInstanceOf(TransferResult.KeyReused.class);
	}

	@Test
	void theSameKeyOfAnotherCustomerIsAnIndependentRequest() {
		IdempotencyKey key = key();
		UUID other = UUID.randomUUID();
		UUID otherSource = UUID.randomUUID();
		when(accounts.get(other, otherSource)).thenReturn(account(otherSource, other, "1000007777", "PYG", AccountStatus.ACTIVE));

		sentinel.transfer(command(key, "100", null));
		TransferResult second = sentinel.transfer(
				new TransferCommand(other, key, otherSource, DESTINATION_NUMBER, "100", null));

		assertThat(second).isInstanceOf(TransferResult.Completed.class);
		assertThat(idempotency.size()).isEqualTo(2);
	}

	@Test
	void concurrentDuplicateDiscardsItsOwnWorkAndAnswersFromTheFirstRequest() {
		IdempotencyKey key = key();
		TransferResult.Completed first = (TransferResult.Completed) sentinel.transfer(command(key, "100", null));
		// The second request looked before the first one committed: its fast path finds nothing, the insert collides.
		idempotency.hideNextFind();

		TransferResult second = sentinel.transfer(command(key, "100", null));

		assertThat(second).isEqualTo(first);
		verify(postTransfer).post(SOURCE_ID, DESTINATION_ID, pyg("100"), pyg("100"), first.transfer().id(), null);
		verify(audit).completed(any());
		assertThat(dailyUsage.total()).isEqualTo(pyg("100"));
	}

	@Test
	void metricsCountOnlyTheRequestThatProducedTheResult() {
		IdempotencyKey key = key();
		sentinel.transfer(command(key, "100", null));
		sentinel.transfer(command(key, "100", null));
		// A reuse of the key with another body records nothing, so it is not a transfer either.
		sentinel.transfer(command(key, "200", null));

		assertThat(metrics.events).containsExactly("completed");
		// The duration is latency, so it covers the three requests.
		assertThat(metrics.durations).hasSize(3);
	}

	@Test
	void metricsCountARejectionWithItsReason() {
		when(postTransfer.post(any(), any(), any(), any(), any(), any())).thenThrow(new InsufficientFundsException());

		sentinel.transfer(command("100", null));

		assertThat(metrics.events).containsExactly("rejected:INSUFFICIENT_FUNDS");
	}

	@Test
	void aCompletedTransferAppendsOneOutboxEventWithMaskedNumbersAndNoOtherTransferDoes() {
		TransferResult.Completed completed = (TransferResult.Completed) sentinel.transfer(command("1500000", null));

		ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
		verify(outbox, times(1)).append(captor.capture());
		OutboxEvent event = captor.getValue();
		assertThat(event.status()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.aggregateId()).isEqualTo(completed.transfer().id());
		assertThat(event.message().type()).isEqualTo(TransferEventType.TRANSFER_COMPLETED);
		assertThat(event.message().sourceMaskedNumber()).isEqualTo("****1234");
		assertThat(event.message().destinationMaskedNumber()).isEqualTo("****4321");
		assertThat(event.message().amount()).isEqualTo("1500000");
		assertThat(event.message().toString()).doesNotContain("1000001234").doesNotContain(DESTINATION_NUMBER);
	}

	@Test
	void aRejectedTransferAndAReplayAppendNoOutboxEvent() {
		when(postTransfer.post(any(), any(), any(), any(), any(), any())).thenThrow(new InsufficientFundsException());
		IdempotencyKey key = key();

		sentinel.transfer(command(key, "1500000", null));
		sentinel.transfer(command(key, "1500000", null));

		verify(outbox, never()).append(any());
	}

	@Test
	void theCoreReportsTheDuplicateSoThatItsTransactionIsRolledBack() {
		IdempotencyKey key = key();
		sentinel.transfer(command(key, "100", null));
		idempotency.hideNextFind();
		TransferExecution execution = new TransferExecution(accounts, new TransferQuoter(destinations, rates), postTransfer, transfers, idempotency,
				dailyUsage, businessDay, audit, outbox, new DailyLimit(pyg("20000000"), usd("3000.00")),
				Clock.fixed(NOW, ZoneOffset.UTC));

		assertThatThrownBy(() -> execution.execute(command(key, "100", null)))
			.isInstanceOf(DuplicateIdempotencyKeyException.class);

		// It never got to the rules, the lock, the debit or the audit.
		verify(postTransfer, times(1)).post(eq(SOURCE_ID), eq(DESTINATION_ID), eq(pyg("100")), eq(pyg("100")), any(), eq(null));
		verify(audit, times(1)).completed(any());
	}

	@Test
	void concurrentDuplicateWithAnotherBodyIsReused() {
		IdempotencyKey key = key();
		sentinel.transfer(command(key, "100", null));
		idempotency.hideNextFind();

		assertThat(sentinel.transfer(command(key, "999", null))).isInstanceOf(TransferResult.KeyReused.class);
	}

	// ---- helpers

	private void assertNothingRecorded() {
		assertThat(transfers.count()).isZero();
		assertThat(idempotency.size()).isZero();
		assertThat(calls).isEmpty();
		verifyNoInteractions(postTransfer, audit);
	}

	private void assertRejectedWithoutMovingMoney(Transfer transfer) {
		assertThat(transfers.stored(transfer.id()).status()).isEqualTo(TransferStatus.RECHAZADA);
		assertThat(idempotency.size()).isEqualTo(1);
		assertThat(calls).isEmpty();
		verifyNoInteractions(postTransfer);
		verify(audit).rejected(transfer);
		verify(audit, never()).completed(any());
	}

	private static ExchangeRate rate() {
		return new ExchangeRate(UUID.randomUUID(), new BigDecimal("7300"), new BigDecimal("7400"),
				Instant.parse("2026-01-01T03:00:00Z"));
	}

	private static Transfer rejected(TransferResult result, RejectionReason reason) {
		TransferResult.Rejected rejected = (TransferResult.Rejected) result;
		assertThat(rejected.transfer().rejectionReason()).isEqualTo(reason);
		return rejected.transfer();
	}

	private static IdempotencyKey key() {
		return new IdempotencyKey(UUID.randomUUID());
	}

	private static TransferCommand command(String amount, String description) {
		return command(key(), amount, description);
	}

	private static TransferCommand command(IdempotencyKey key, String amount, String description) {
		return new TransferCommand(CUSTOMER, key, SOURCE_ID, DESTINATION_NUMBER, amount, description);
	}

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	private static Money usd(String amount) {
		return new Money(new BigDecimal(amount), Currency.USD);
	}

	private static Account account(UUID id, UUID customer, String number, String currency, AccountStatus status) {
		return new Account(id, customer, new AccountNumber(number),
				new Money(new BigDecimal("1000000"), Currency.valueOf(currency)), status);
	}

	private static AccountSummary summary(UUID id, String number, Currency currency, AccountStatus status) {
		return new AccountSummary(id, new AccountNumber(number), currency, status);
	}

	/** In-memory transfers. */
	private static final class FakeTransfers implements TransferOutputPort {

		private final Map<UUID, Transfer> store = new HashMap<>();

		@Override
		public void insert(Transfer transfer) {
			store.put(transfer.id(), transfer);
		}

		@Override
		public void update(Transfer transfer) {
			store.put(transfer.id(), transfer);
		}

		@Override
		public Optional<Transfer> findById(UUID id) {
			return Optional.ofNullable(store.get(id));
		}

		@Override
		public Optional<Transfer> lockById(UUID id) {
			return findById(id);
		}

		Transfer stored(UUID id) {
			return store.get(id);
		}

		int count() {
			return store.size();
		}

	}

	/** In-memory keys. {@code hideNextFind} simulates a request that looked before the other one committed. */
	private static final class FakeIdempotency implements IdempotencyOutputPort {

		private record Id(UUID customerId, UUID key) {
		}

		private final Map<Id, IdempotencyRecord> store = new HashMap<>();

		private boolean hideNextFind;

		@Override
		public Optional<IdempotencyRecord> find(UUID customerId, IdempotencyKey key) {
			if (hideNextFind) {
				hideNextFind = false;
				return Optional.empty();
			}
			return Optional.ofNullable(store.get(new Id(customerId, key.value())));
		}

		@Override
		public InsertResult insert(IdempotencyRecord record) {
			Id id = new Id(record.customerId(), record.key().value());
			if (store.containsKey(id)) {
				return new InsertResult.AlreadyExists();
			}
			store.put(id, record);
			return new InsertResult.Inserted();
		}

		void hideNextFind() {
			hideNextFind = true;
		}

		int size() {
			return store.size();
		}

	}

	/** In-memory total of the day (one customer, one currency is enough for these tests). */
	private final class FakeDailyUsage implements DailyUsageOutputPort {

		private final List<String> calls;

		private Money total = pyg("0");

		FakeDailyUsage(List<String> calls) {
			this.calls = calls;
		}

		@Override
		public Money lockForUpdate(UUID customerId, Currency currency, LocalDate businessDay) {
			calls.add("lock");
			return total.currency() == currency ? total : new Money(BigDecimal.ZERO, currency);
		}

		@Override
		public void add(UUID customerId, Currency currency, LocalDate businessDay, Money amount) {
			calls.add("add");
			total = total.currency() == currency ? total.plus(amount) : amount;
		}

		@Override
		public void subtract(UUID customerId, Currency currency, LocalDate businessDay, Money amount) {
			calls.add("subtract");
			total = total.minus(amount);
		}

		void preload(Money money) {
			total = money;
		}

		Money total() {
			return total;
		}

	}

}

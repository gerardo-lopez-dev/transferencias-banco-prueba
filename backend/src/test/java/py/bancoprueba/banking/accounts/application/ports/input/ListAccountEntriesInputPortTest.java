package py.bancoprueba.banking.accounts.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.application.ports.output.AccountAccessAuditPort;
import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.ports.output.LedgerEntryOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.DateRange;
import py.bancoprueba.banking.accounts.domain.vo.EntryPage;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;

/** Pure unit tests of the use case against fake ports (no Spring). */
class ListAccountEntriesInputPortTest {

	private static final UUID ANA = UUID.randomUUID();

	private static final UUID CARLOS = UUID.randomUUID();

	private final Account anaUsd = new Account(UUID.randomUUID(), ANA, new AccountNumber("1000005678"),
			new Money(new BigDecimal("2500.00"), Currency.USD), AccountStatus.ACTIVE);

	private final Account carlos = new Account(UUID.randomUUID(), CARLOS, new AccountNumber("2000004321"),
			new Money(new BigDecimal("8000000"), Currency.PYG), AccountStatus.ACTIVE);

	private final List<String> audit = new ArrayList<>();

	private final FakeEntries entries = new FakeEntries();

	/** Same zone as production, built from java.time: the expected instants below are derived from it, not typed in. */
	private final ZoneId asuncion = ZoneId.of("America/Asuncion");

	private final ListAccountEntriesInputPort useCase = new ListAccountEntriesInputPort(
			new GetCustomerAccountInputPort(new FakeAccounts(), (c, a) -> audit.add(c + "->" + a)), entries,
			day -> day.atStartOfDay(asuncion).toInstant());

	@Test
	void ownAccountReturnsThePageAndAsksWithItsCurrency() {
		EntryPage page = useCase.list(ANA, anaUsd.id(), DateRange.unbounded(), new PageRequest(2, 10));

		assertThat(page.page()).isEqualTo(2);
		assertThat(entries.accountId).isEqualTo(anaUsd.id());
		assertThat(entries.currency).isEqualTo(Currency.USD);
		assertThat(entries.pageRequest).isEqualTo(new PageRequest(2, 10));
		assertThat(audit).isEmpty();
	}

	@Test
	void noRangeMeansNoBounds() {
		useCase.list(ANA, anaUsd.id(), DateRange.unbounded(), new PageRequest(0, 20));

		assertThat(entries.from).isNull();
		assertThat(entries.to).isNull();
	}

	@Test
	void rangeBecomesStartOfFromDayUntilStartOfTheDayAfterToDayInAsuncion() {
		LocalDate day = LocalDate.of(2026, 11, 10);

		useCase.list(ANA, anaUsd.id(), new DateRange(day, day), new PageRequest(0, 20));

		assertThat(entries.from).isEqualTo(day.atStartOfDay(asuncion).toInstant());
		assertThat(entries.to).isEqualTo(day.plusDays(1).atStartOfDay(asuncion).toInstant());
		// Paraguay is UTC-3 all year since 2024, so the day starts at 03:00Z (and not at midnight UTC).
		assertThat(entries.from).isEqualTo(Instant.parse("2026-11-10T03:00:00Z"));
		assertThat(entries.to).isEqualTo(Instant.parse("2026-11-11T03:00:00Z"));
	}

	@Test
	void openEndedRangesBoundOnlyOneSide() {
		LocalDate day = LocalDate.of(2026, 11, 10);

		useCase.list(ANA, anaUsd.id(), new DateRange(day, null), new PageRequest(0, 20));
		assertThat(entries.from).isNotNull();
		assertThat(entries.to).isNull();

		useCase.list(ANA, anaUsd.id(), new DateRange(null, day), new PageRequest(0, 20));
		assertThat(entries.from).isNull();
		assertThat(entries.to).isNotNull();
	}

	@Test
	void foreignAccountIsAuditedGivesNotFoundAndNeverTouchesTheEntries() {
		assertThatThrownBy(() -> useCase.list(ANA, carlos.id(), DateRange.unbounded(), new PageRequest(0, 20)))
			.isInstanceOf(AccountNotFoundException.class);

		assertThat(audit).containsExactly(ANA + "->" + carlos.id());
		assertThat(entries.calls).isZero();
	}

	@Test
	void missingAccountIsNotFoundAndNotAudited() {
		assertThatThrownBy(() -> useCase.list(ANA, UUID.randomUUID(), DateRange.unbounded(), new PageRequest(0, 20)))
			.isInstanceOf(AccountNotFoundException.class);

		assertThat(audit).isEmpty();
		assertThat(entries.calls).isZero();
	}

	private final class FakeAccounts implements AccountOutputPort {

		@Override
		public List<Account> findByCustomerId(UUID customerId) {
			return List.of(anaUsd, carlos).stream().filter(a -> a.belongsTo(customerId)).toList();
		}

		@Override
		public Optional<Account> findById(UUID accountId) {
			return List.of(anaUsd, carlos).stream().filter(a -> a.id().equals(accountId)).findFirst();
		}

		@Override
		public List<Account> findAllById(java.util.Collection<UUID> accountIds) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<Account> findByNumber(AccountNumber number) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<Account> lockInOrder(List<UUID> idsInLockOrder) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void updateBalance(Account account) {
			throw new UnsupportedOperationException();
		}

	}

	private static final class FakeEntries implements LedgerEntryOutputPort {

		private int calls;

		private UUID accountId;

		private Currency currency;

		private Instant from;

		private Instant to;

		private PageRequest pageRequest;

		@Override
		public void append(LedgerEntry entry) {
			throw new UnsupportedOperationException();
		}

		@Override
		public EntryPage findPage(UUID accountId, Currency currency, Instant fromInclusive, Instant toExclusive,
				PageRequest pageRequest) {
			this.calls++;
			this.accountId = accountId;
			this.currency = currency;
			this.from = fromInclusive;
			this.to = toExclusive;
			this.pageRequest = pageRequest;
			return new EntryPage(List.of(), pageRequest.page(), pageRequest.size(), 0);
		}

	}

}

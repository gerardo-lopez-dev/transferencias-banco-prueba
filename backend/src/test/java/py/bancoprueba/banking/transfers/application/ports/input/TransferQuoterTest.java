package py.bancoprueba.banking.transfers.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.application.ports.input.TransferQuoter.Quote;
import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;
import py.bancoprueba.banking.transfers.domain.vo.RateSide;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/** The quoter with fake ports: every reason in its order, the same currency without a rate, and the conversions. */
class TransferQuoterTest {

	private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

	private static final AccountNumber SOURCE_NUMBER = new AccountNumber("1000001234");

	private static final AccountNumber DESTINATION_NUMBER = new AccountNumber("2000004321");

	private static final ExchangeRate RATE = new ExchangeRate(UUID.randomUUID(), new BigDecimal("7300"),
			new BigDecimal("7400"), Instant.parse("2026-11-21T03:00:00Z"));

	private final List<Instant> rateReads = new ArrayList<>();

	private Optional<AccountSummary> destination = Optional.empty();

	private Optional<ExchangeRate> rate = Optional.of(RATE);

	private final TransferQuoter quoter = new TransferQuoter(number -> destination, now -> {
		rateReads.add(now);
		return rate;
	});

	private static Account source(String number, Currency currency, AccountStatus status) {
		return new Account(UUID.randomUUID(), UUID.randomUUID(), new AccountNumber(number),
				new Money(BigDecimal.ZERO, currency), status);
	}

	private static AccountSummary summary(UUID id, Currency currency, AccountStatus status) {
		return new AccountSummary(id, DESTINATION_NUMBER, currency, status);
	}

	private static Money pyg(String value) {
		return new Money(new BigDecimal(value), Currency.PYG);
	}

	private static Money usd(String value) {
		return new Money(new BigDecimal(value), Currency.USD);
	}

	@Test
	void aMissingDestinationIsRefusedWithoutAnAccount() {
		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.ACTIVE), DESTINATION_NUMBER,
				pyg("1000"), NOW);

		assertThat(quote).isEqualTo(new Quote.Refused(RejectionReason.DESTINATION_NOT_FOUND, null));
	}

	@Test
	void theSameAccountIsRefusedBeforeAnythingElse() {
		Account source = source("1000001234", Currency.PYG, AccountStatus.INACTIVE);
		destination = Optional.of(summary(source.id(), Currency.USD, AccountStatus.INACTIVE));

		Quote quote = quoter.quote(source, DESTINATION_NUMBER, pyg("1000"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Refused.class,
				refused -> assertThat(refused.reason()).isEqualTo(RejectionReason.SAME_ACCOUNT));
	}

	@Test
	void anInactiveDestinationIsRefusedBeforeAnInactiveSource() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.PYG, AccountStatus.INACTIVE));

		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.INACTIVE), DESTINATION_NUMBER,
				pyg("1000"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Refused.class, refused -> {
			assertThat(refused.reason()).isEqualTo(RejectionReason.DESTINATION_INACTIVE);
			assertThat(refused.destination()).isEqualTo(destination.get());
		});
	}

	@Test
	void anInactiveSourceIsRefusedBeforeLookingForARate() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.USD, AccountStatus.ACTIVE));

		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.INACTIVE), DESTINATION_NUMBER,
				pyg("1000"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Refused.class,
				refused -> assertThat(refused.reason()).isEqualTo(RejectionReason.SOURCE_INACTIVE));
		assertThat(rateReads).isEmpty();
	}

	@Test
	void withoutARateTheDifferentCurrencyIsRefused() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.USD, AccountStatus.ACTIVE));
		rate = Optional.empty();

		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.ACTIVE), DESTINATION_NUMBER,
				pyg("1500000"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Refused.class, refused -> {
			assertThat(refused.reason()).isEqualTo(RejectionReason.EXCHANGE_RATE_UNAVAILABLE);
			assertThat(refused.destination()).isEqualTo(destination.get());
		});
		assertThat(rateReads).containsExactly(NOW);
	}

	@Test
	void aConversionThatRoundsToZeroIsTooSmall() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.USD, AccountStatus.ACTIVE));

		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.ACTIVE), DESTINATION_NUMBER,
				pyg("1"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Refused.class,
				refused -> assertThat(refused.reason()).isEqualTo(RejectionReason.AMOUNT_TOO_SMALL));
	}

	@Test
	void theSameCurrencyIsPricedWithoutConversionAndWithoutReadingAnyRate() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.PYG, AccountStatus.ACTIVE));

		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.ACTIVE), DESTINATION_NUMBER,
				pyg("1500000"), NOW);

		assertThat(quote).isEqualTo(new Quote.Priced(destination.get(), pyg("1500000"), null));
		assertThat(rateReads).isEmpty();
	}

	@Test
	void pygToUsdIsPricedAtTheSellRate() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.USD, AccountStatus.ACTIVE));

		Quote quote = quoter.quote(source("1000001234", Currency.PYG, AccountStatus.ACTIVE), DESTINATION_NUMBER,
				pyg("1500000"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Priced.class, priced -> {
			assertThat(priced.credited()).isEqualTo(usd("202.70"));
			assertThat(priced.destination()).isEqualTo(destination.get());
			assertThat(priced.conversion().side()).isEqualTo(RateSide.SELL);
			assertThat(priced.conversion().rate()).isEqualByComparingTo("7400");
			assertThat(priced.conversion().rateId()).isEqualTo(RATE.id());
		});
	}

	@Test
	void usdToPygIsPricedAtTheBuyRate() {
		destination = Optional.of(summary(UUID.randomUUID(), Currency.PYG, AccountStatus.ACTIVE));

		Quote quote = quoter.quote(source("1000005678", Currency.USD, AccountStatus.ACTIVE), DESTINATION_NUMBER,
				usd("100.00"), NOW);

		assertThat(quote).isInstanceOfSatisfying(Quote.Priced.class, priced -> {
			assertThat(priced.credited()).isEqualTo(pyg("730000"));
			assertThat(priced.conversion().side()).isEqualTo(RateSide.BUY);
		});
	}

}

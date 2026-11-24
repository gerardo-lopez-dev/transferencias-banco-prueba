package py.bancoprueba.banking.transfers.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/** The conversion of D3: one HALF_EVEN rounding, the right side of the rate. Plain Java, no Spring. */
class ExchangeRateTest {

	private static final Instant FROM = Instant.parse("2026-01-01T03:00:00Z");

	private static ExchangeRate rate(String buy, String sell) {
		return new ExchangeRate(UUID.randomUUID(), new BigDecimal(buy), new BigDecimal(sell), FROM);
	}

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	private static Money usd(String amount) {
		return new Money(new BigDecimal(amount), Currency.USD);
	}

	@Test
	void pygToUsdDividesBySellRate() {
		ExchangeRate rate = rate("7300", "7400");

		Conversion conversion = rate.convert(pyg("1500000"), Currency.USD);

		assertThat(conversion.credited()).isEqualTo(usd("202.70"));
		assertThat(conversion.side()).isEqualTo(RateSide.SELL);
		assertThat(conversion.rate()).isEqualByComparingTo("7400");
		assertThat(conversion.rateId()).isEqualTo(rate.id());
	}

	@Test
	void usdToPygMultipliesByBuyRate() {
		Conversion conversion = rate("7300", "7400").convert(usd("100.00"), Currency.PYG);

		assertThat(conversion.credited()).isEqualTo(pyg("730000"));
		assertThat(conversion.side()).isEqualTo(RateSide.BUY);
		assertThat(conversion.rate()).isEqualByComparingTo("7300");
	}

	@Test
	void halfEvenRoundsAnExactTieToTheEvenDigit() {
		// 1 USD * 7300.5 = 7300.5 -> 7300 (even); 1 USD * 7301.5 = 7301.5 -> 7302 (even)
		assertThat(rate("7300.5", "7400").convert(usd("1.00"), Currency.PYG).credited()).isEqualTo(pyg("7300"));
		assertThat(rate("7301.5", "7400").convert(usd("1.00"), Currency.PYG).credited()).isEqualTo(pyg("7302"));
	}

	@Test
	void aTinyAmountConvertsToZero() {
		Conversion conversion = rate("7300", "7400").convert(pyg("1"), Currency.USD);

		assertThat(conversion.credited().isZero()).isTrue();
		assertThat(conversion.credited().currency()).isEqualTo(Currency.USD);
	}

	@Test
	void theSameCurrencyIsAProgrammingError() {
		ExchangeRate rate = rate("7300", "7400");

		assertThatThrownBy(() -> rate.convert(pyg("1000"), Currency.PYG)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> rate.convert(usd("10.00"), Currency.USD)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theRateValuesAreValidated() {
		assertThatThrownBy(() -> rate("0", "7400")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> rate("-1", "7400")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> rate("7400", "7399")).isInstanceOf(IllegalArgumentException.class);
		assertThat(rate("7400", "7400").sell()).isEqualByComparingTo("7400");
	}

}

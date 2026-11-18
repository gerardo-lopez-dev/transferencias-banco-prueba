package py.bancoprueba.banking.transfers.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

class DailyLimitTest {

	private static final DailyLimit LIMIT = new DailyLimit(new Money(new BigDecimal("20000000"), Currency.PYG),
			new Money(new BigDecimal("3000.00"), Currency.USD));

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	private static Money usd(String amount) {
		return new Money(new BigDecimal(amount), Currency.USD);
	}

	@Test
	void exactlyTheLimitIsAllowed() {
		assertThat(LIMIT.allows(pyg("0"), pyg("20000000"))).isTrue();
		assertThat(LIMIT.allows(pyg("19000000"), pyg("1000000"))).isTrue();
		assertThat(LIMIT.allows(usd("2999.99"), usd("0.01"))).isTrue();
	}

	@Test
	void oneUnitMoreIsNotAllowed() {
		assertThat(LIMIT.allows(pyg("0"), pyg("20000001"))).isFalse();
		assertThat(LIMIT.allows(pyg("19000000"), pyg("1000001"))).isFalse();
		assertThat(LIMIT.allows(usd("2999.99"), usd("0.02"))).isFalse();
	}

	@Test
	void eachCurrencyHasItsOwnLimit() {
		assertThat(LIMIT.limitFor(Currency.PYG)).isEqualTo(pyg("20000000"));
		assertThat(LIMIT.limitFor(Currency.USD)).isEqualTo(usd("3000.00"));
		assertThat(LIMIT.allows(pyg("0"), pyg("3000"))).isTrue();
	}

	@Test
	void theTotalAndTheAmountMustShareTheCurrency() {
		assertThatThrownBy(() -> LIMIT.allows(pyg("0"), usd("1"))).isInstanceOf(CurrencyMismatchException.class);
	}

	@Test
	void theLimitsMustBeInTheirCurrencyAndPositive() {
		assertThatThrownBy(() -> new DailyLimit(usd("1"), usd("1"))).isInstanceOf(CurrencyMismatchException.class);
		assertThatThrownBy(() -> new DailyLimit(pyg("0"), usd("1"))).isInstanceOf(IllegalArgumentException.class);
	}

}

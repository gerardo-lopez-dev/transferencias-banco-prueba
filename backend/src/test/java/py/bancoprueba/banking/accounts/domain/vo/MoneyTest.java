package py.bancoprueba.banking.accounts.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;

class MoneyTest {

	@Test
	void currenciesHaveTheirScale() {
		assertThat(Currency.PYG.scale()).isZero();
		assertThat(Currency.USD.scale()).isEqualTo(2);
	}

	@Test
	void pygAmountTakesScaleZero() {
		Money money = new Money(new BigDecimal("15000000.0000"), Currency.PYG);
		assertThat(money.amount().scale()).isZero();
		assertThat(money.amount().toPlainString()).isEqualTo("15000000");
	}

	@Test
	void usdAmountTakesScaleTwo() {
		assertThat(new Money(new BigDecimal("2500"), Currency.USD).amount().toPlainString()).isEqualTo("2500.00");
		assertThat(new Money(new BigDecimal("2500.5000"), Currency.USD).amount().toPlainString()).isEqualTo("2500.50");
	}

	@Test
	void plainStringNeverUsesScientificNotation() {
		assertThat(new Money(new BigDecimal("1E+7"), Currency.PYG).amount().toPlainString()).isEqualTo("10000000");
	}

	@Test
	void zeroIsAllowed() {
		assertThat(new Money(BigDecimal.ZERO, Currency.PYG).amount().toPlainString()).isEqualTo("0");
	}

	@Test
	void rejectsNegativeAmount() {
		assertThatThrownBy(() -> new Money(new BigDecimal("-1"), Currency.PYG)).isInstanceOf(InvalidMoneyException.class);
	}

	@Test
	void rejectsDecimalsInPygInsteadOfRounding() {
		assertThatThrownBy(() -> new Money(new BigDecimal("100.50"), Currency.PYG)).isInstanceOf(InvalidMoneyException.class);
	}

	@Test
	void rejectsMoreThanTwoDecimalsInUsd() {
		assertThatThrownBy(() -> new Money(new BigDecimal("1.005"), Currency.USD)).isInstanceOf(InvalidMoneyException.class);
	}

	@Test
	void rejectsNulls() {
		assertThatThrownBy(() -> new Money(null, Currency.PYG)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new Money(BigDecimal.ONE, null)).isInstanceOf(NullPointerException.class);
	}


	@Test
	void plusAndMinusKeepTheScaleOfTheCurrency() {
		assertThat(new Money(new BigDecimal("1.10"), Currency.USD).plus(new Money(new BigDecimal("2.20"), Currency.USD))
			.amount().toPlainString()).isEqualTo("3.30");
		assertThat(new Money(new BigDecimal("10"), Currency.PYG).minus(new Money(new BigDecimal("4"), Currency.PYG))
			.amount().toPlainString()).isEqualTo("6");
	}

	@Test
	void minusBelowZeroIsRejected() {
		assertThatThrownBy(() -> new Money(BigDecimal.ONE, Currency.PYG).minus(new Money(BigDecimal.TEN, Currency.PYG)))
			.isInstanceOf(InvalidMoneyException.class);
	}

	@Test
	void differentCurrenciesCannotBeCombinedOrCompared() {
		Money guaranies = new Money(BigDecimal.ONE, Currency.PYG);
		Money dollars = new Money(BigDecimal.ONE, Currency.USD);
		assertThatThrownBy(() -> guaranies.plus(dollars)).isInstanceOf(CurrencyMismatchException.class);
		assertThatThrownBy(() -> guaranies.minus(dollars)).isInstanceOf(CurrencyMismatchException.class);
		assertThatThrownBy(() -> guaranies.isLessThan(dollars)).isInstanceOf(CurrencyMismatchException.class);
	}

	@Test
	void comparisons() {
		Money one = new Money(BigDecimal.ONE, Currency.PYG);
		Money two = new Money(new BigDecimal("2"), Currency.PYG);
		assertThat(one.isLessThan(two)).isTrue();
		assertThat(two.isGreaterThan(one)).isTrue();
		assertThat(one.isGreaterThan(one)).isFalse();
		assertThat(one.isLessThan(one)).isFalse();
		assertThat(new Money(BigDecimal.ZERO, Currency.PYG).isZero()).isTrue();
	}

}

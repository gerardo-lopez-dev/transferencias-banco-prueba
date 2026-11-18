package py.bancoprueba.banking.accounts.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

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

}

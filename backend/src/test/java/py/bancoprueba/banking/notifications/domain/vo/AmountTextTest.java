package py.bancoprueba.banking.notifications.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AmountTextTest {

	@Test
	void guaraniesHaveDotsForThousandsAndNoDecimals() {
		assertThat(AmountText.of("PYG", "1500000")).isEqualTo("PYG 1.500.000");
		assertThat(AmountText.of("PYG", "1000")).isEqualTo("PYG 1.000");
		assertThat(AmountText.of("PYG", "500")).isEqualTo("PYG 500");
		assertThat(AmountText.of("PYG", "20000000")).isEqualTo("PYG 20.000.000");
	}

	@Test
	void dollarsHaveACommaForTheDecimalsAndKeepBothDigits() {
		assertThat(AmountText.of("USD", "2500.00")).isEqualTo("USD 2.500,00");
		assertThat(AmountText.of("USD", "25.50")).isEqualTo("USD 25,50");
		assertThat(AmountText.of("USD", "0.05")).isEqualTo("USD 0,05");
	}

	@Test
	void aHugeAmountIsExactBecauseNoDoubleIsInvolved() {
		assertThat(AmountText.of("USD", "999999999999999.99")).isEqualTo("USD 999.999.999.999.999,99");
	}

}

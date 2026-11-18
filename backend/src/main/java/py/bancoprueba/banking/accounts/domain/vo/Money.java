package py.bancoprueba.banking.accounts.domain.vo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;

/**
 * An exact, non-negative amount in a currency. The amount takes the scale of the currency (PYG 0,
 * USD 2). Extra decimals are rejected, never rounded in silence (CONSTITUTION §I.1).
 */
public record Money(BigDecimal amount, Currency currency) {

	public Money {
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(currency, "currency");
		if (amount.signum() < 0) {
			throw new InvalidMoneyException("The amount cannot be negative");
		}
		try {
			amount = amount.setScale(currency.scale(), RoundingMode.UNNECESSARY);
		}
		catch (ArithmeticException e) {
			throw new InvalidMoneyException("The amount has more decimals than " + currency + " allows");
		}
	}

}

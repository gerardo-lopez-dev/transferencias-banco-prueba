package py.bancoprueba.banking.transfers.domain.vo;

import java.util.Objects;

import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * The most a customer may transfer in one currency in one business day (D6). Exactly the limit is allowed; one more
 * unit is not.
 */
public record DailyLimit(Money pyg, Money usd) {

	public DailyLimit {
		Objects.requireNonNull(pyg, "pyg");
		Objects.requireNonNull(usd, "usd");
		if (pyg.currency() != Currency.PYG || usd.currency() != Currency.USD) {
			throw new CurrencyMismatchException("The PYG limit must be in PYG and the USD limit in USD");
		}
		if (pyg.isZero() || usd.isZero()) {
			throw new IllegalArgumentException("A daily limit must be greater than zero");
		}
	}

	public Money limitFor(Currency currency) {
		return switch (currency) {
			case PYG -> pyg;
			case USD -> usd;
		};
	}

	/** Whether {@code currentTotal} (what was already transferred today) plus {@code amount} stays within the limit. */
	public boolean allows(Money currentTotal, Money amount) {
		return !currentTotal.plus(amount).isGreaterThan(limitFor(amount.currency()));
	}

}

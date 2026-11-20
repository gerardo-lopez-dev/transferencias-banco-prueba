package py.bancoprueba.banking.transfers.domain.vo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * The bank's PYG per USD rate (D3): {@code buy} is what the bank pays for USD, {@code sell} what it charges. The
 * conversion rounds once, at the end, with HALF_EVEN (no bias on exact ties).
 */
public record ExchangeRate(UUID id, BigDecimal buy, BigDecimal sell, Instant validFrom) {

	public ExchangeRate {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(buy, "buy");
		Objects.requireNonNull(sell, "sell");
		Objects.requireNonNull(validFrom, "validFrom");
		if (buy.signum() <= 0) {
			throw new IllegalArgumentException("The buy rate must be greater than zero");
		}
		if (sell.compareTo(buy) < 0) {
			throw new IllegalArgumentException("The sell rate cannot be lower than the buy rate");
		}
	}

	/**
	 * Converts {@code amount} into {@code target}. The result can be zero when the amount is too small.
	 *
	 * @throws IllegalArgumentException if both currencies are the same (a programming error: do not call)
	 */
	public Conversion convert(Money amount, Currency target) {
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(target, "target");
		if (amount.currency() == target) {
			throw new IllegalArgumentException("Source and target currency are the same: " + target);
		}
		return switch (target) {
			case USD -> new Conversion(id, sell, RateSide.SELL, new Money(
					amount.amount().divide(sell, target.scale(), RoundingMode.HALF_EVEN), target));
			case PYG -> new Conversion(id, buy, RateSide.BUY, new Money(
					amount.amount().multiply(buy).setScale(target.scale(), RoundingMode.HALF_EVEN), target));
		};
	}

}

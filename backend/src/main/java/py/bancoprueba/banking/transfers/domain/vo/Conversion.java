package py.bancoprueba.banking.transfers.domain.vo;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * The result of converting a transfer between currencies: the rate used (and which side of it) and what the
 * destination receives. Stored with the transfer so a reversal never reads a rate again (D6, D7).
 */
public record Conversion(UUID rateId, BigDecimal rate, RateSide side, Money credited) {

	public Conversion {
		Objects.requireNonNull(rateId, "rateId");
		Objects.requireNonNull(rate, "rate");
		Objects.requireNonNull(side, "side");
		Objects.requireNonNull(credited, "credited");
		if (rate.signum() <= 0) {
			throw new IllegalArgumentException("The rate must be greater than zero");
		}
	}

}

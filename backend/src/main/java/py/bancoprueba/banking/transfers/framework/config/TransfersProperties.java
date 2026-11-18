package py.bancoprueba.banking.transfers.framework.config;

import java.math.BigDecimal;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.vo.DailyLimit;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;

/**
 * Typed settings of the transfers module (J4), validated at startup. The defaults live in {@code application.yml}.
 *
 * @param dailyLimit     the most a customer may transfer per currency and business day
 * @param reversalWindow how long after its completion a transfer can be reversed, for example {@code PT24H}
 */
@Validated
@ConfigurationProperties("banking.transfers")
public record TransfersProperties(@NotNull @Valid DailyLimitProperties dailyLimit, @NotNull Duration reversalWindow) {

	/** @param pyg in guaranies (no decimals), for example 20000000 @param usd in dollars, for example 3000.00 */
	public record DailyLimitProperties(@NotNull @Positive BigDecimal pyg, @NotNull @Positive BigDecimal usd) {
	}

	/** The domain limit. A value with more decimals than its currency allows fails here, at startup. */
	public DailyLimit toDailyLimit() {
		return new DailyLimit(new Money(dailyLimit.pyg(), Currency.PYG), new Money(dailyLimit.usd(), Currency.USD));
	}

	/** The domain window. Zero or negative fails here, at startup. */
	public ReversalWindow toReversalWindow() {
		return new ReversalWindow(reversalWindow);
	}

}

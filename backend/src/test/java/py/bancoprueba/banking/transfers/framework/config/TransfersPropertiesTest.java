package py.bancoprueba.banking.transfers.framework.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.vo.DailyLimit;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;

/** The typed limit is validated at startup (J4): an invalid value stops the application. */
class TransfersPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(UserConfigurations.of(TransfersConfig.class));

	@Test
	void bindsTheLimitsToTheDomain() {
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=20000000", "banking.transfers.daily-limit.usd=3000.00", "banking.transfers.reversal-window=PT24H")
			.run(context -> {
				DailyLimit limit = context.getBean(DailyLimit.class);
				assertThat(limit.limitFor(Currency.PYG)).isEqualTo(new Money(new BigDecimal("20000000"), Currency.PYG));
				assertThat(limit.limitFor(Currency.USD).amount().toPlainString()).isEqualTo("3000.00");
			});
	}

	@Test
	void bindsTheReversalWindow() {
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=20000000", "banking.transfers.daily-limit.usd=3000.00",
				"banking.transfers.reversal-window=PT24H").run(context -> {
					assertThat(context.getBean(ReversalWindow.class).value()).isEqualTo(Duration.ofHours(24));
				});
	}

	@Test
	void aMissingZeroOrNegativeReversalWindowFailsTheStartup() {
		String[] limits = { "banking.transfers.daily-limit.pyg=20000000", "banking.transfers.daily-limit.usd=3000.00" };
		runner.withPropertyValues(limits).run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues(limits).withPropertyValues("banking.transfers.reversal-window=PT0S")
			.run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues(limits).withPropertyValues("banking.transfers.reversal-window=-PT1H")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void aMissingLimitFailsTheStartup() {
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=20000000")
			.run(context -> assertThat(context).hasFailed());
		runner.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void aZeroOrNegativeLimitFailsTheStartup() {
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=0", "banking.transfers.daily-limit.usd=3000.00", "banking.transfers.reversal-window=PT24H")
			.run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=20000000", "banking.transfers.daily-limit.usd=-1", "banking.transfers.reversal-window=PT24H")
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void moreDecimalsThanTheCurrencyAllowsFailsTheStartup() {
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=20000000.5", "banking.transfers.daily-limit.usd=3000.00", "banking.transfers.reversal-window=PT24H")
			.run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues("banking.transfers.daily-limit.pyg=20000000", "banking.transfers.daily-limit.usd=3000.001", "banking.transfers.reversal-window=PT24H")
			.run(context -> assertThat(context).hasFailed());
	}

}

package py.bancoprueba.banking.accounts.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.EntryType;
import py.bancoprueba.banking.accounts.domain.vo.Money;

class LedgerEntryTest {

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	private static LedgerEntry entry(Money amount, Money balanceAfter, AccountNumber counterparty) {
		return new LedgerEntry(UUID.randomUUID(), UUID.randomUUID(), EntryType.DEBIT, amount, balanceAfter,
				"Pago", counterparty, Instant.parse("2026-11-10T12:00:00Z"));
	}

	@Test
	void validEntryWithAndWithoutCounterparty() {
		assertThat(entry(pyg("1000"), pyg("500"), null).counterpartyNumber()).isNull();
		assertThat(entry(pyg("1000"), pyg("500"), new AccountNumber("2000004321")).counterpartyNumber().masked())
			.isEqualTo("****4321");
	}

	@Test
	void amountMustBeGreaterThanZero() {
		assertThatThrownBy(() -> entry(pyg("0"), pyg("500"), null)).isInstanceOf(InvalidMoneyException.class);
	}

	@Test
	void amountAndBalanceShareTheCurrency() {
		assertThatThrownBy(() -> entry(pyg("10"), new Money(new BigDecimal("5.00"), Currency.USD), null))
			.isInstanceOf(InvalidMoneyException.class);
	}

	@Test
	void toStringNeverShowsTheFullCounterpartyNumber() {
		assertThat(entry(pyg("1000"), pyg("500"), new AccountNumber("2000004321")).toString())
			.doesNotContain("2000004321");
	}

}

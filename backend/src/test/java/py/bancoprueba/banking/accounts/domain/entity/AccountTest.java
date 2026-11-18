package py.bancoprueba.banking.accounts.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

class AccountTest {

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	private static Money usd(String amount) {
		return new Money(new BigDecimal(amount), Currency.USD);
	}

	private static Account account(Money balance) {
		return new Account(UUID.randomUUID(), UUID.randomUUID(), new AccountNumber("1000001234"), balance,
				AccountStatus.ACTIVE);
	}

	@Test
	void debitReturnsANewAccountWithTheLowerBalance() {
		Account original = account(pyg("1000"));

		Account debited = original.debit(pyg("400"));

		assertThat(debited.balance()).isEqualTo(pyg("600"));
		assertThat(original.balance()).isEqualTo(pyg("1000"));
		assertThat(debited.id()).isEqualTo(original.id());
	}

	@Test
	void debitOfTheWholeBalanceLeavesZero() {
		assertThat(account(usd("10.50")).debit(usd("10.50")).balance()).isEqualTo(usd("0"));
	}

	@Test
	void debitAboveTheBalanceFails() {
		Account original = account(pyg("1000"));

		assertThatThrownBy(() -> original.debit(pyg("1001"))).isInstanceOf(InsufficientFundsException.class);
		assertThat(original.balance()).isEqualTo(pyg("1000"));
	}

	@Test
	void creditReturnsANewAccountWithTheHigherBalance() {
		Account original = account(usd("1.25"));

		assertThat(original.credit(usd("2.50")).balance()).isEqualTo(usd("3.75"));
		assertThat(original.balance()).isEqualTo(usd("1.25"));
	}

	@Test
	void anotherCurrencyIsRejectedInBothDirections() {
		Account guaranies = account(pyg("1000"));

		assertThatThrownBy(() -> guaranies.debit(usd("1"))).isInstanceOf(CurrencyMismatchException.class);
		assertThatThrownBy(() -> guaranies.credit(usd("1"))).isInstanceOf(CurrencyMismatchException.class);
	}

}

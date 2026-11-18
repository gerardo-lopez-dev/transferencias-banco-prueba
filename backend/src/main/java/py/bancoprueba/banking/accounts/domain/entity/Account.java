package py.bancoprueba.banking.accounts.domain.entity;

import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * A customer's bank account. Immutable: {@link #debit} and {@link #credit} return a new account with the new balance.
 *
 * @param id     opaque identifier used by the API (never the account number)
 * @param balance available balance, in the currency of the account
 */
public record Account(UUID id, UUID customerId, AccountNumber number, Money balance, AccountStatus status) {

	public Account {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(customerId, "customerId");
		Objects.requireNonNull(number, "number");
		Objects.requireNonNull(balance, "balance");
		Objects.requireNonNull(status, "status");
	}

	public boolean belongsTo(UUID customer) {
		return customerId.equals(customer);
	}


	/**
	 * The account after taking the amount out of it.
	 *
	 * @throws InsufficientFundsException if the balance is lower than the amount
	 * @throws CurrencyMismatchException  if the amount is not in the currency of the account
	 */
	public Account debit(Money amount) {
		requireOwnCurrency(amount);
		if (balance.isLessThan(amount)) {
			throw new InsufficientFundsException();
		}
		return new Account(id, customerId, number, balance.minus(amount), status);
	}

	/**
	 * The account after adding the amount to it.
	 *
	 * @throws CurrencyMismatchException if the amount is not in the currency of the account
	 */
	public Account credit(Money amount) {
		requireOwnCurrency(amount);
		return new Account(id, customerId, number, balance.plus(amount), status);
	}

	private void requireOwnCurrency(Money amount) {
		Objects.requireNonNull(amount, "amount");
		if (amount.currency() != balance.currency()) {
			throw new CurrencyMismatchException("The account is in " + balance.currency() + ", not in " + amount.currency());
		}
	}

}

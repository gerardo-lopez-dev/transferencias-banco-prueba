package py.bancoprueba.banking.accounts.domain.entity;

import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * A customer's bank account. Immutable: the methods that change the balance arrive with the transfers (EP-05).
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

}

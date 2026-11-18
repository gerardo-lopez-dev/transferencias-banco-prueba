package py.bancoprueba.banking.accounts.domain.entity;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.EntryType;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * One debit or credit of an account. It never changes once written (CONSTITUTION §I.3): a correction is a
 * new entry.
 *
 * @param amount             always greater than zero; {@code type} says the direction
 * @param balanceAfter       balance of the account right after this entry, in the same currency
 * @param counterpartyNumber the other account of a transfer, or {@code null} when there is none (a deposit)
 */
public record LedgerEntry(UUID id, UUID accountId, EntryType type, Money amount, Money balanceAfter,
		String description, AccountNumber counterpartyNumber, Instant occurredAt) {

	public LedgerEntry {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(accountId, "accountId");
		Objects.requireNonNull(type, "type");
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(balanceAfter, "balanceAfter");
		Objects.requireNonNull(description, "description");
		Objects.requireNonNull(occurredAt, "occurredAt");
		if (amount.amount().signum() == 0) {
			throw new InvalidMoneyException("The amount of an entry must be greater than zero");
		}
		if (amount.currency() != balanceAfter.currency()) {
			throw new InvalidMoneyException("The amount and the balance must share the currency");
		}
	}

}

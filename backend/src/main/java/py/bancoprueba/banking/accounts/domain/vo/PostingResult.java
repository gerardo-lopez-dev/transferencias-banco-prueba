package py.bancoprueba.banking.accounts.domain.vo;

import java.util.Objects;

import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;

/** What a transfer left in the two accounts: their new state and the two entries written. */
public record PostingResult(Account source, Account destination, LedgerEntry debit, LedgerEntry credit) {

	public PostingResult {
		Objects.requireNonNull(source, "source");
		Objects.requireNonNull(destination, "destination");
		Objects.requireNonNull(debit, "debit");
		Objects.requireNonNull(credit, "credit");
	}

}

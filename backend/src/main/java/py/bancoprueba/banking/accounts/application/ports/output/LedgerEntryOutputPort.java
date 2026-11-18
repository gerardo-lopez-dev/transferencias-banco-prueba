package py.bancoprueba.banking.accounts.application.ports.output;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.EntryPage;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;

/** Outbound port: ledger entry storage (read side; the entries are written with the transfers, EP-05). */
public interface LedgerEntryOutputPort {

	/**
	 * One page of the entries of an account, ordered by date descending and then by id descending.
	 *
	 * @param currency      currency of the account, which all its amounts use
	 * @param fromInclusive first instant to include, or {@code null} for no lower bound
	 * @param toExclusive   first instant to leave out, or {@code null} for no upper bound
	 */
	EntryPage findPage(UUID accountId, Currency currency, Instant fromInclusive, Instant toExclusive,
			PageRequest pageRequest);

}

package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.mappers;

import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.EntryType;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.LedgerEntryData;

/** Maps the persistence model ({@link LedgerEntryData}) to the domain {@link LedgerEntry}. */
public final class LedgerEntryMapper {

	private LedgerEntryMapper() {
	}

	/**
	 * @param currency      currency of the account, which all its amounts use
	 * @param counterparties numbers of the counterpart accounts, by account id
	 */
	public static LedgerEntry toDomain(LedgerEntryData data, Currency currency,
			Map<UUID, AccountNumber> counterparties) {
		AccountNumber counterparty = data.getCounterpartyAccountId() == null ? null
				: counterparties.get(data.getCounterpartyAccountId());
		return new LedgerEntry(data.getId(), data.getAccountId(), EntryType.valueOf(data.getType()),
				new Money(data.getAmount(), currency), new Money(data.getBalanceAfter(), currency),
				data.getDescription(), counterparty, data.getCounterpartyAccountId(), data.getTransferId(),
				data.getOccurredAt().toInstant(ZoneOffset.UTC));
	}

}

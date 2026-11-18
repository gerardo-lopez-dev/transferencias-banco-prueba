package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.mappers;

import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.AccountData;

/** Maps the persistence model ({@link AccountData}) to the domain {@link Account}. */
public final class AccountMapper {

	private AccountMapper() {
	}

	public static Account toDomain(AccountData data) {
		return new Account(data.getId(), data.getCustomerId(), new AccountNumber(data.getAccountNumber()),
				new Money(data.getBalance(), Currency.valueOf(data.getCurrency())),
				AccountStatus.valueOf(data.getStatus()));
	}

}

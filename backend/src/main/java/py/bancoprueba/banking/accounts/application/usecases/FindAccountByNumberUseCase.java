package py.bancoprueba.banking.accounts.application.usecases;

import java.util.Optional;

import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;

/** Use case: resolve an account by its full number, for a module that needs to know the destination of a transfer. */
public interface FindAccountByNumberUseCase {

	/** The account with that number, whoever owns it, or empty when there is none. Takes no lock. */
	Optional<AccountSummary> find(AccountNumber number);

}

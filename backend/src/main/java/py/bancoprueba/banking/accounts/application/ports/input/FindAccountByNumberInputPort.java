package py.bancoprueba.banking.accounts.application.ports.input;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.FindAccountByNumberUseCase;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;

/** Use case: find an account by number. It never exposes the balance or the owner of someone else's account. */
@Service
@Transactional(readOnly = true)
public class FindAccountByNumberInputPort implements FindAccountByNumberUseCase {

	private final AccountOutputPort accounts;

	public FindAccountByNumberInputPort(AccountOutputPort accounts) {
		this.accounts = accounts;
	}

	@Override
	public Optional<AccountSummary> find(AccountNumber number) {
		return accounts.findByNumber(number)
			.map(account -> new AccountSummary(account.id(), account.number(), account.balance().currency(),
					account.status()));
	}

}

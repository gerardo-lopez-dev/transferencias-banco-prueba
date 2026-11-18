package py.bancoprueba.banking.accounts.application.ports.input;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.FindMaskedAccountNumbersUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;

/** Use case: the masked numbers of a set of accounts, in one query. */
@Service
@Transactional(readOnly = true)
public class FindMaskedAccountNumbersInputPort implements FindMaskedAccountNumbersUseCase {

	private final AccountOutputPort accounts;

	public FindMaskedAccountNumbersInputPort(AccountOutputPort accounts) {
		this.accounts = accounts;
	}

	@Override
	public Map<UUID, String> find(Collection<UUID> accountIds) {
		if (accountIds.isEmpty()) {
			return Map.of();
		}
		return accounts.findAllById(accountIds)
			.stream()
			.collect(Collectors.toUnmodifiableMap(Account::id, account -> account.number().masked(), (a, b) -> a));
	}

}

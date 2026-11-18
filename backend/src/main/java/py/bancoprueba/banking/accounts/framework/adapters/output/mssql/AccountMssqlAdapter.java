package py.bancoprueba.banking.accounts.framework.adapters.output.mssql;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.mappers.AccountMapper;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository.AccountRepository;

@Repository
class AccountMssqlAdapter implements AccountOutputPort {

	private final AccountRepository repository;

	AccountMssqlAdapter(AccountRepository repository) {
		this.repository = repository;
	}

	@Override
	public List<Account> findByCustomerId(UUID customerId) {
		return repository.findByCustomerIdOrderByCurrencyAscAccountNumberAsc(customerId)
			.stream()
			.map(AccountMapper::toDomain)
			.toList();
	}

	@Override
	public Optional<Account> findById(UUID accountId) {
		return repository.findById(accountId).map(AccountMapper::toDomain);
	}

}

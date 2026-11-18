package py.bancoprueba.banking.accounts.framework.adapters.output.mssql;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import jakarta.persistence.EntityManager;

import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.AccountData;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.mappers.AccountMapper;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository.AccountRepository;

@Repository
class AccountMssqlAdapter implements AccountOutputPort {

	private final AccountRepository repository;

	private final EntityManager entityManager;

	AccountMssqlAdapter(AccountRepository repository, EntityManager entityManager) {
		this.repository = repository;
		this.entityManager = entityManager;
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


	@Override
	public List<Account> findAllById(Collection<UUID> accountIds) {
		return repository.findAllById(accountIds).stream().map(AccountMapper::toDomain).toList();
	}

	@Override
	public Optional<Account> findByNumber(AccountNumber number) {
		return repository.findByAccountNumber(number.value()).map(AccountMapper::toDomain);
	}

	@Override
	public List<Account> lockInOrder(List<UUID> idsInLockOrder) {
		List<Account> locked = new ArrayList<>(idsInLockOrder.size());
		for (UUID id : idsInLockOrder) {
			AccountData data = repository.findByIdForUpdate(id).orElseThrow(AccountNotFoundException::new);
			// An account already loaded in this transaction keeps its old state in memory: re-read it under the lock.
			entityManager.refresh(data);
			locked.add(AccountMapper.toDomain(data));
		}
		return List.copyOf(locked);
	}

	@Override
	public void updateBalance(Account account) {
		AccountData data = repository.findById(account.id()).orElseThrow(AccountNotFoundException::new);
		data.setBalance(account.balance().amount());
		repository.saveAndFlush(data);
	}

}

package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.AccountData;

public interface AccountRepository extends JpaRepository<AccountData, UUID> {

	List<AccountData> findByCustomerIdOrderByCurrencyAscAccountNumberAsc(UUID customerId);


	Optional<AccountData> findByAccountNumber(String accountNumber);

	/** Row lock until the end of the transaction. On SQL Server Hibernate sends {@code WITH (UPDLOCK, HOLDLOCK, ROWLOCK)}. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from AccountData a where a.id = :id")
	Optional<AccountData> findByIdForUpdate(@Param("id") UUID id);

}

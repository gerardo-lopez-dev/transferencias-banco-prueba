package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.AccountData;

public interface AccountRepository extends JpaRepository<AccountData, UUID> {

	List<AccountData> findByCustomerIdOrderByCurrencyAscAccountNumberAsc(UUID customerId);

}

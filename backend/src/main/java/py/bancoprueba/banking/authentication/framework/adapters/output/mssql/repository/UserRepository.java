package py.bancoprueba.banking.authentication.framework.adapters.output.mssql.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.authentication.framework.adapters.output.mssql.data.UserData;

public interface UserRepository extends JpaRepository<UserData, UUID> {

	Optional<UserData> findByUsername(String username);

	List<UserData> findByCustomerIdIn(Collection<UUID> customerIds);

}

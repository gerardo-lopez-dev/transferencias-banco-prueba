package py.bancoprueba.banking.accounts.application.ports.output;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.Account;

/** Outbound port: account storage. */
public interface AccountOutputPort {

	List<Account> findByCustomerId(UUID customerId);

	Optional<Account> findById(UUID accountId);

}

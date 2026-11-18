package py.bancoprueba.banking.authentication.application.ports.output;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import py.bancoprueba.banking.authentication.domain.entity.User;

/** Outbound port: user lookup. */
public interface UserOutputPort {

	Optional<User> findByUsername(String username);

	/** The users of those customers (a customer without a user is left out). */
	List<User> findByCustomerIds(Collection<UUID> customerIds);

}

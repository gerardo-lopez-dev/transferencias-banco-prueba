package py.bancoprueba.banking.authentication.application.usecases;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Use case: the usernames of some customers, for a module that shows who did something (the operator's list of
 * transfers). It exposes only the username: never the password hash, the role or the personal data of the customer.
 */
public interface FindUsernamesByCustomerIdsUseCase {

	/** One query for all the ids. A customer without a user is not in the result. */
	Map<UUID, String> find(Collection<UUID> customerIds);

}

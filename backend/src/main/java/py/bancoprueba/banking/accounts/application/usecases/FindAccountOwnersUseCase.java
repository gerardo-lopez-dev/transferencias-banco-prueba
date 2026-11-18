package py.bancoprueba.banking.accounts.application.usecases;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Use case: who owns each account, for a module that reacts to events that point to accounts by id (the
 * notifications). It exposes only the owner's customer id: never the number, the balance or the name.
 */
public interface FindAccountOwnersUseCase {

	/** Account id to customer id, in one query. An id that does not exist is not in the result. Takes no lock. */
	Map<UUID, UUID> find(Collection<UUID> accountIds);

}

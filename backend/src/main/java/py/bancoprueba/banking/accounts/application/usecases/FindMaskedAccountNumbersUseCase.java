package py.bancoprueba.banking.accounts.application.usecases;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Use case: how accounts are shown ({@code ****1234}), for a module that lists records that point to accounts by id
 * (the transfers). It exposes nothing but the masked number: never the full number, the balance or the owner.
 */
public interface FindMaskedAccountNumbersUseCase {

	/** One query for all the ids. An id that does not exist is not in the result. Takes no lock. */
	Map<UUID, String> find(Collection<UUID> accountIds);

}

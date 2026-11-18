package py.bancoprueba.banking.authentication.application.ports.input;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.authentication.application.ports.output.UserOutputPort;
import py.bancoprueba.banking.authentication.application.usecases.FindUsernamesByCustomerIdsUseCase;
import py.bancoprueba.banking.authentication.domain.entity.User;

/** Use case: the usernames of a set of customers, in one query. */
@Service
@Transactional(readOnly = true)
public class FindUsernamesByCustomerIdsInputPort implements FindUsernamesByCustomerIdsUseCase {

	private final UserOutputPort users;

	public FindUsernamesByCustomerIdsInputPort(UserOutputPort users) {
		this.users = users;
	}

	@Override
	public Map<UUID, String> find(Collection<UUID> customerIds) {
		if (customerIds.isEmpty()) {
			return Map.of();
		}
		return users.findByCustomerIds(customerIds)
			.stream()
			.collect(Collectors.toUnmodifiableMap(User::customerId, User::username, (a, b) -> a));
	}

}

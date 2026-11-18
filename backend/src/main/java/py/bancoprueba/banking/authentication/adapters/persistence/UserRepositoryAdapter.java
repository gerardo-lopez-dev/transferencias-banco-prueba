package py.bancoprueba.banking.authentication.adapters.persistence;

import java.util.Optional;

import org.springframework.stereotype.Repository;

import py.bancoprueba.banking.authentication.domain.Role;
import py.bancoprueba.banking.authentication.domain.User;
import py.bancoprueba.banking.authentication.domain.UserRepository;

@Repository
class UserRepositoryAdapter implements UserRepository {

	private final UserJpaRepository jpa;

	UserRepositoryAdapter(UserJpaRepository jpa) {
		this.jpa = jpa;
	}

	@Override
	public Optional<User> findByUsername(String username) {
		return jpa.findByUsername(username).map(UserRepositoryAdapter::toDomain);
	}

	private static User toDomain(UserJpaEntity e) {
		return new User(e.getId(), e.getUsername(), e.getPasswordHash(), Role.valueOf(e.getRole()),
				e.getCustomerId(), e.isActive());
	}

}

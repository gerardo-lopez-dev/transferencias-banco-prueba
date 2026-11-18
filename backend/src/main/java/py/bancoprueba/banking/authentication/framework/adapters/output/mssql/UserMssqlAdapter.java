package py.bancoprueba.banking.authentication.framework.adapters.output.mssql;

import java.util.Optional;

import org.springframework.stereotype.Repository;

import py.bancoprueba.banking.authentication.application.ports.output.UserOutputPort;
import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.framework.adapters.output.mssql.mappers.UserMssqlMapper;
import py.bancoprueba.banking.authentication.framework.adapters.output.mssql.repository.UserRepository;

@Repository
class UserMssqlAdapter implements UserOutputPort {

	private final UserRepository repository;

	UserMssqlAdapter(UserRepository repository) {
		this.repository = repository;
	}

	@Override
	public Optional<User> findByUsername(String username) {
		return repository.findByUsername(username).map(UserMssqlMapper::toDomain);
	}

}

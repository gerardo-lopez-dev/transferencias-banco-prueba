package py.bancoprueba.banking.authentication.application.ports.output;

import java.util.Optional;

import py.bancoprueba.banking.authentication.domain.entity.User;

/** Outbound port: user lookup. */
public interface UserOutputPort {

	Optional<User> findByUsername(String username);

}

package py.bancoprueba.banking.authentication.domain;

import java.util.Optional;

/** Outbound port: user lookup. */
public interface UserRepository {

	Optional<User> findByUsername(String username);

}

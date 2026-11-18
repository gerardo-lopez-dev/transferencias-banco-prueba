package py.bancoprueba.banking.authentication.application.usecases;

import py.bancoprueba.banking.authentication.domain.vo.IssuedToken;
import py.bancoprueba.banking.authentication.domain.vo.Role;

/** Use case: authenticate with username and password and issue an access token. */
public interface LogInUseCase {

	/** Result of a successful login. */
	record Result(IssuedToken token, String username, Role role) {
	}

	Result execute(String username, String password);

}

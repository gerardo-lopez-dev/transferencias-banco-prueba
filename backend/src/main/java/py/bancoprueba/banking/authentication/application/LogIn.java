package py.bancoprueba.banking.authentication.application;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.authentication.domain.InvalidCredentialsException;
import py.bancoprueba.banking.authentication.domain.IssuedToken;
import py.bancoprueba.banking.authentication.domain.PasswordVerifier;
import py.bancoprueba.banking.authentication.domain.Role;
import py.bancoprueba.banking.authentication.domain.TokenIssuer;
import py.bancoprueba.banking.authentication.domain.User;
import py.bancoprueba.banking.authentication.domain.UserRepository;

/**
 * Use case: authenticate with username and password and issue an access token.
 * Every failure is the same {@link InvalidCredentialsException}, and a password check always runs
 * (against a dummy hash when the user is missing or inactive) to even out response times (ADR-007).
 */
@Service
@Transactional(readOnly = true)
public class LogIn {

	/** Result of a successful login. */
	public record Result(IssuedToken token, String username, Role role) {
	}

	private final UserRepository users;

	private final PasswordVerifier passwordVerifier;

	private final TokenIssuer tokenIssuer;

	/** Same algorithm and parameters as the real hashes, computed once. */
	private final String dummyHash;

	public LogIn(UserRepository users, PasswordVerifier passwordVerifier, TokenIssuer tokenIssuer) {
		this.users = users;
		this.passwordVerifier = passwordVerifier;
		this.tokenIssuer = tokenIssuer;
		this.dummyHash = passwordVerifier.hash(UUID.randomUUID().toString());
	}

	public Result execute(String username, String password) {
		Optional<User> found = users.findByUsername(username).filter(User::active);
		String hash = found.map(User::passwordHash).orElse(dummyHash);
		boolean matches = passwordVerifier.matches(password, hash);
		if (found.isEmpty() || !matches) {
			throw new InvalidCredentialsException();
		}
		User user = found.get();
		return new Result(tokenIssuer.issue(user), user.username(), user.role());
	}

}

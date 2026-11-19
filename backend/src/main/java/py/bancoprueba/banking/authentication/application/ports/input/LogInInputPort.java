package py.bancoprueba.banking.authentication.application.ports.input;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.authentication.application.ports.output.LoginAttemptOutputPort;
import py.bancoprueba.banking.authentication.application.ports.output.PasswordVerifierOutputPort;
import py.bancoprueba.banking.authentication.application.ports.output.TokenIssuerOutputPort;
import py.bancoprueba.banking.authentication.application.ports.output.UserOutputPort;
import py.bancoprueba.banking.authentication.application.usecases.LogInUseCase;
import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.domain.exception.InvalidCredentialsException;

/**
 * Use case: authenticate with username and password and issue an access token.
 * Every failure is the same {@link InvalidCredentialsException}, and a password check always runs
 * (against a dummy hash when the user is missing or inactive) to even out response times (ADR-007).
 * Each attempt leaves one audit event: success in this transaction, failure in an independent one so
 * the rollback caused by the exception does not lose it (never with the password or the token).
 * After repeated failures the account waits: during the wait even the correct password is rejected, with the same
 * exception, and the attempt neither adds to the counter nor extends the wait (HU-02.4).
 */
@Service
@Transactional
public class LogInInputPort implements LogInUseCase {

	private static final int USERNAME_MAX = 50;

	private final UserOutputPort users;

	private final PasswordVerifierOutputPort passwordVerifier;

	private final TokenIssuerOutputPort tokenIssuer;

	private final RecordAuditEventUseCase audit;

	private final LoginAttemptOutputPort loginAttempts;

	private final Clock clock;

	/** Same algorithm and parameters as the real hashes, computed once. */
	private final String dummyHash;

	public LogInInputPort(UserOutputPort users, PasswordVerifierOutputPort passwordVerifier,
			TokenIssuerOutputPort tokenIssuer, RecordAuditEventUseCase audit, LoginAttemptOutputPort loginAttempts,
			Clock clock) {
		this.users = users;
		this.passwordVerifier = passwordVerifier;
		this.tokenIssuer = tokenIssuer;
		this.audit = audit;
		this.loginAttempts = loginAttempts;
		this.clock = clock;
		this.dummyHash = passwordVerifier.hash(UUID.randomUUID().toString());
	}

	@Override
	public Result execute(String username, String password) {
		Instant now = clock.instant();
		Optional<User> found = users.findByUsername(username).filter(User::active);
		if (found.isPresent() && found.get().isThrottledAt(now)) {
			// Same hashing work as a normal attempt, and the result is thrown away: the answer is the same 401.
			passwordVerifier.matches(password, dummyHash);
			audit.recordIndependently(AuditAction.LOGIN_THROTTLED, truncate(username, USERNAME_MAX), null, null,
					"THROTTLED");
			throw new InvalidCredentialsException();
		}
		String hash = found.map(User::passwordHash).orElse(dummyHash);
		boolean matches = passwordVerifier.matches(password, hash);
		if (found.isEmpty() || !matches) {
			found.ifPresent(user -> loginAttempts.recordFailure(user.id(), now));
			audit.recordIndependently(AuditAction.LOGIN_FAILED, truncate(username, USERNAME_MAX), null, null,
					"INVALID_CREDENTIALS");
			throw new InvalidCredentialsException();
		}
		User user = found.get();
		if (user.failedLogins() > 0) {
			loginAttempts.reset(user.id());
		}
		audit.record(AuditAction.LOGIN_SUCCEEDED, user.username(), user.role().name(), null, "OK");
		return new Result(tokenIssuer.issue(user), user.username(), user.role());
	}

	private static String truncate(String value, int max) {
		return value == null || value.length() <= max ? value : value.substring(0, max);
	}

}

package py.bancoprueba.banking.authentication.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.authentication.application.ports.output.LoginAttemptOutputPort;
import py.bancoprueba.banking.authentication.application.ports.output.PasswordVerifierOutputPort;
import py.bancoprueba.banking.authentication.application.ports.output.TokenIssuerOutputPort;
import py.bancoprueba.banking.authentication.application.ports.output.UserOutputPort;
import py.bancoprueba.banking.authentication.application.usecases.LogInUseCase;
import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.domain.exception.InvalidCredentialsException;
import py.bancoprueba.banking.authentication.domain.vo.IssuedToken;
import py.bancoprueba.banking.authentication.domain.vo.LoginThrottlePolicy;
import py.bancoprueba.banking.authentication.domain.vo.Role;

/** The login flow with the throttle, over in-memory ports and a movable clock (no Spring, no database). */
class LogInInputPortTest {

	private static final Instant START = Instant.parse("2026-11-19T12:00:00Z");

	private final LoginThrottlePolicy policy = new LoginThrottlePolicy(5, Duration.ofSeconds(30), Duration.ofHours(1));

	private final Map<UUID, User> store = new HashMap<>();

	private final List<String> audited = new ArrayList<>();

	private final List<UUID> failuresRecorded = new ArrayList<>();

	private final MovableClock clock = new MovableClock(START);

	private LogInInputPort logIn;

	private UUID userId;

	@BeforeEach
	void setUp() {
		userId = UUID.randomUUID();
		store.put(userId, new User(userId, "cliente1", "hash:Cliente1!2026", Role.CLIENTE, UUID.randomUUID(), true, 0,
				null));
		UserOutputPort users = usersPort();
		PasswordVerifierOutputPort verifier = new PasswordVerifierOutputPort() {
			@Override
			public boolean matches(String rawPassword, String passwordHash) {
				return passwordHash.equals("hash:" + rawPassword);
			}

			@Override
			public String hash(String rawPassword) {
				return "hash:" + rawPassword;
			}
		};
		TokenIssuerOutputPort issuer = user -> new IssuedToken("token", 900);
		RecordAuditEventUseCase audit = new RecordAuditEventUseCase() {
			@Override
			public void record(AuditAction action, String actor, String role, String resource, String result) {
				audited.add(action + ":" + actor + ":" + result);
			}

			@Override
			public void recordIndependently(AuditAction action, String actor, String role, String resource,
					String result) {
				audited.add(action + ":" + actor + ":" + result);
			}
		};
		LoginAttemptOutputPort attempts = new LoginAttemptOutputPort() {
			@Override
			public void recordFailure(UUID id, Instant now) {
				failuresRecorded.add(id);
				User u = store.get(id);
				int failures = u.failedLogins() + 1;
				Duration delay = policy.delayAfter(failures);
				Instant until = delay.isZero() ? u.lockedUntil() : now.plus(delay);
				store.put(id, new User(id, u.username(), u.passwordHash(), u.role(), u.customerId(), u.active(),
						failures, until));
			}

			@Override
			public void reset(UUID id) {
				User u = store.get(id);
				store.put(id, new User(id, u.username(), u.passwordHash(), u.role(), u.customerId(), u.active(), 0,
						null));
			}
		};
		logIn = new LogInInputPort(users, verifier, issuer, audit, attempts, clock);
	}

	private UserOutputPort usersPort() {
		return new UserOutputPort() {
			@Override
			public Optional<User> findByUsername(String username) {
				return store.values().stream().filter(u -> u.username().equals(username)).findFirst();
			}

			@Override
			public List<User> findByCustomerIds(Collection<UUID> customerIds) {
				return List.of();
			}
		};
	}

	private void fail(int times) {
		for (int i = 0; i < times; i++) {
			assertThatThrownBy(() -> logIn.execute("cliente1", "wrong")).isInstanceOf(InvalidCredentialsException.class);
		}
	}

	@Test
	void fiveFailuresThenTheCorrectPasswordLogsIn() {
		fail(5);

		LogInUseCase.Result result = logIn.execute("cliente1", "Cliente1!2026");

		assertThat(result.token().value()).isEqualTo("token");
		assertThat(store.get(userId).failedLogins()).isZero();
	}

	@Test
	void theSixthFailurePutsTheAccountOnWaitAndStaysLoginFailed() {
		fail(6);

		assertThat(store.get(userId).lockedUntil()).isEqualTo(START.plusSeconds(30));
		assertThat(audited).hasSize(6).allMatch(e -> e.equals("LOGIN_FAILED:cliente1:INVALID_CREDENTIALS"));
	}

	@Test
	void duringTheWaitTheCorrectPasswordIsRejectedAuditedAndNotCounted() {
		fail(6);
		audited.clear();
		clock.advance(Duration.ofSeconds(10));

		assertThatThrownBy(() -> logIn.execute("cliente1", "Cliente1!2026"))
			.isInstanceOf(InvalidCredentialsException.class);
		assertThatThrownBy(() -> logIn.execute("cliente1", "wrong")).isInstanceOf(InvalidCredentialsException.class);

		assertThat(audited).containsExactly("LOGIN_THROTTLED:cliente1:THROTTLED", "LOGIN_THROTTLED:cliente1:THROTTLED");
		assertThat(store.get(userId).failedLogins()).isEqualTo(6);
		assertThat(store.get(userId).lockedUntil()).isEqualTo(START.plusSeconds(30));
		assertThat(failuresRecorded).hasSize(6);
	}

	@Test
	void afterTheWaitAFailureDoublesIt() {
		fail(6);
		clock.advance(Duration.ofSeconds(31));

		fail(1);

		assertThat(store.get(userId).failedLogins()).isEqualTo(7);
		assertThat(store.get(userId).lockedUntil()).isEqualTo(START.plusSeconds(31).plus(Duration.ofMinutes(1)));
	}

	@Test
	void afterTheWaitTheCorrectPasswordLogsInAndResetsTheCounter() {
		fail(6);
		clock.advance(Duration.ofSeconds(31));

		logIn.execute("cliente1", "Cliente1!2026");

		assertThat(store.get(userId).failedLogins()).isZero();
		assertThat(store.get(userId).lockedUntil()).isNull();
		fail(5);
		assertThat(store.get(userId).lockedUntil()).isNull();
	}

	@Test
	void aSuccessWithoutFailuresDoesNotTouchTheCounter() {
		logIn.execute("cliente1", "Cliente1!2026");

		assertThat(failuresRecorded).isEmpty();
		assertThat(audited).containsExactly("LOGIN_SUCCEEDED:cliente1:OK");
	}

	@Test
	void anUnknownUserNeverWritesAndIsAuditedAsFailed() {
		for (int i = 0; i < 10; i++) {
			assertThatThrownBy(() -> logIn.execute("ghost", "x")).isInstanceOf(InvalidCredentialsException.class);
		}

		assertThat(failuresRecorded).isEmpty();
		assertThat(audited).hasSize(10).allMatch(e -> e.equals("LOGIN_FAILED:ghost:INVALID_CREDENTIALS"));
	}

	@Test
	void theDummyHashIsVerifiedWhenTheAccountWaitsOrTheUserIsMissing() {
		int[] verifications = { 0 };
		PasswordVerifierOutputPort counting = new PasswordVerifierOutputPort() {
			@Override
			public boolean matches(String rawPassword, String passwordHash) {
				verifications[0]++;
				return false;
			}

			@Override
			public String hash(String rawPassword) {
				return "dummy";
			}
		};
		store.put(userId, new User(userId, "cliente1", "h", Role.CLIENTE, UUID.randomUUID(), true, 6,
				START.plusSeconds(30)));
		LogInInputPort counted = new LogInInputPort(usersPort(), counting, user -> new IssuedToken("t", 1), new NoAudit(), new NoAttempts(), clock);

		assertThatThrownBy(() -> counted.execute("cliente1", "x")).isInstanceOf(InvalidCredentialsException.class);
		assertThatThrownBy(() -> counted.execute("ghost", "x")).isInstanceOf(InvalidCredentialsException.class);

		assertThat(verifications[0]).isEqualTo(2);
	}

	private static final class NoAudit implements RecordAuditEventUseCase {

		@Override
		public void record(AuditAction action, String actor, String role, String resource, String result) {
		}

		@Override
		public void recordIndependently(AuditAction action, String actor, String role, String resource,
				String result) {
		}

	}

	private static final class NoAttempts implements LoginAttemptOutputPort {

		@Override
		public void recordFailure(UUID userId, Instant now) {
		}

		@Override
		public void reset(UUID userId) {
		}

	}

	private static final class MovableClock extends Clock {

		private Instant now;

		MovableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration by) {
			now = now.plus(by);
		}

		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}

	}

}

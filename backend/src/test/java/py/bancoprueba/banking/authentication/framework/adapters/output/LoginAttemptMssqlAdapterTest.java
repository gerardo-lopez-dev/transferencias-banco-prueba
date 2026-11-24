package py.bancoprueba.banking.authentication.framework.adapters.output;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.authentication.application.ports.output.LoginAttemptOutputPort;

/** The throttle columns and the counter, against a real SQL Server (own user per test, so the seed is untouched). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class LoginAttemptMssqlAdapterTest {

	@Autowired
	private LoginAttemptOutputPort attempts;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private UUID userId;

	@BeforeEach
	void insertUser() {
		userId = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id, active)
				SELECT ?, ?, password_hash, role, customer_id, 1
				FROM authentication.tbq_users WHERE username = N'cliente2'
				""", userId.toString(), "throttle-" + userId.toString().substring(0, 8));
	}

	@AfterEach
	void deleteUser() {
		jdbc.update("DELETE FROM authentication.tbq_users WHERE id = ?", userId.toString());
	}

	private int failedLogins() {
		return jdbc.queryForObject("SELECT failed_logins FROM authentication.tbq_users WHERE id = ?", Integer.class,
				userId.toString());
	}

	private Instant lockedUntil() {
		Timestamp ts = jdbc.queryForObject("SELECT locked_until FROM authentication.tbq_users WHERE id = ?",
				Timestamp.class, userId.toString());
		return ts == null ? null : ts.toLocalDateTime().toInstant(java.time.ZoneOffset.UTC);
	}

	@Test
	void aNewUserStartsWithoutFailuresAndWithoutWait() {
		assertThat(failedLogins()).isZero();
		assertThat(lockedUntil()).isNull();
	}

	@Test
	void theDatabaseRejectsANegativeCounter() {
		assertThatThrownBy(
				() -> jdbc.update("UPDATE authentication.tbq_users SET failed_logins = -1 WHERE id = ?", userId.toString()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void freeFailuresCountButDoNotWait() {
		for (int i = 0; i < 5; i++) {
			attempts.recordFailure(userId, Instant.now());
		}

		assertThat(failedLogins()).isEqualTo(5);
		assertThat(lockedUntil()).isNull();
	}

	@Test
	void simultaneousFailuresAreEachCountedOnce() throws Exception {
		Instant now = Instant.parse("2026-11-19T12:00:00Z");
		ExecutorService pool = Executors.newFixedThreadPool(6);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<?>> futures = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			futures.add(pool.submit(() -> {
				start.await();
				attempts.recordFailure(userId, now);
				return null;
			}));
		}
		start.countDown();
		for (Future<?> f : futures) {
			f.get();
		}
		pool.shutdown();

		assertThat(failedLogins()).isEqualTo(6);
		// Whichever failure was the 6th, the wait is the 30 s of the 6th: later calls with a lower count wrote nothing.
		assertThat(lockedUntil()).isEqualTo(now.plusSeconds(30));
	}

	@Test
	void theLongestWaitWinsEvenIfAShorterOneWritesLater() {
		for (int i = 0; i < 6; i++) {
			attempts.recordFailure(userId, Instant.parse("2026-11-19T12:00:00Z"));
		}
		Instant longest = lockedUntil();
		// A late write computed from an older "now" must not shorten the wait.
		jdbc.update("UPDATE authentication.tbq_users SET failed_logins = 5 WHERE id = ?", userId.toString());
		attempts.recordFailure(userId, Instant.parse("2026-11-19T11:00:00Z"));

		assertThat(lockedUntil()).isEqualTo(longest);
	}

	@Test
	void theFailureSurvivesARollbackOfTheCallingTransaction() {
		TransactionTemplate tx = new TransactionTemplate(transactionManager);

		assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
			attempts.recordFailure(userId, Instant.now());
			throw new IllegalStateException("login failed");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(failedLogins()).isEqualTo(1);
	}

	@Test
	void resetLeavesZeroAndNoWait() {
		for (int i = 0; i < 6; i++) {
			attempts.recordFailure(userId, Instant.now());
		}
		assertThat(lockedUntil()).isNotNull();

		attempts.reset(userId);

		assertThat(failedLogins()).isZero();
		assertThat(lockedUntil()).isNull();
	}

}

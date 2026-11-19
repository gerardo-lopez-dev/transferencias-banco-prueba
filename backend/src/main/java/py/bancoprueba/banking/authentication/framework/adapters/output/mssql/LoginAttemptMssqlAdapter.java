package py.bancoprueba.banking.authentication.framework.adapters.output.mssql;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.authentication.application.ports.output.LoginAttemptOutputPort;
import py.bancoprueba.banking.authentication.domain.vo.LoginThrottlePolicy;

/**
 * Keeps the counter with two atomic statements, so simultaneous failures are each counted once and the longest wait
 * wins, without reading and writing back an entity.
 */
@Repository
class LoginAttemptMssqlAdapter implements LoginAttemptOutputPort {

	private final JdbcClient jdbc;

	private final LoginThrottlePolicy policy;

	LoginAttemptMssqlAdapter(JdbcClient jdbc, LoginThrottlePolicy policy) {
		this.jdbc = jdbc;
		this.policy = policy;
	}

	/** Its own transaction: the login throws and rolls back, but the failure has to stay. */
	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordFailure(UUID userId, Instant now) {
		jdbc.sql("""
				UPDATE authentication.tbq_users SET failed_logins = failed_logins + 1
				OUTPUT inserted.failed_logins
				WHERE id = :id
				""")
			.param("id", userId.toString())
			.query(Integer.class)
			.optional()
			.ifPresent(failures -> extendWait(userId, now, policy.delayAfter(failures)));
	}

	/** The longest wait wins, whatever the order in which two simultaneous failures write. */
	private void extendWait(UUID userId, Instant now, Duration delay) {
		if (delay.isZero()) {
			return;
		}
		LocalDateTime until = LocalDateTime.ofInstant(now.plus(delay), ZoneOffset.UTC);
		jdbc.sql("""
				UPDATE authentication.tbq_users
				SET locked_until = CASE WHEN locked_until IS NULL OR locked_until < :until THEN :until ELSE locked_until END
				WHERE id = :id
				""").param("until", until).param("id", userId.toString()).update();
	}

	@Override
	public void reset(UUID userId) {
		jdbc.sql("UPDATE authentication.tbq_users SET failed_logins = 0, locked_until = NULL WHERE id = :id")
			.param("id", userId.toString())
			.update();
	}

}

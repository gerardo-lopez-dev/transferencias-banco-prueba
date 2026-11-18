package py.bancoprueba.banking.notifications.framework.adapters.output.mssql;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.notifications.application.ports.output.ProcessedEventOutputPort;

/**
 * SQL Server adapter of the idempotency guard. A repeated event is detected WITHOUT an exception (a primary key
 * violation would mark the transaction rollback-only): the insert is
 * {@code INSERT ... SELECT ... WHERE NOT EXISTS (SELECT ... WITH (UPDLOCK, HOLDLOCK))}. The check locks the key
 * range, so a second delivery of the same event WAITS for the first one to commit and then inserts 0 rows.
 * The primary key stays in the table as the safety net. All SQL is parameterized.
 */
@Repository
class ProcessedEventMssqlAdapter implements ProcessedEventOutputPort {

	private static final String INSERT_IF_ABSENT = """
			INSERT INTO notifications.tbq_processed_events (event_id, processed_at)
			SELECT :eventId, :processedAt
			WHERE NOT EXISTS (
				SELECT 1 FROM notifications.tbq_processed_events WITH (UPDLOCK, HOLDLOCK, ROWLOCK)
				WHERE event_id = :eventId)
			""";

	private final EntityManager entityManager;

	ProcessedEventMssqlAdapter(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean register(UUID eventId, Instant processedAt) {
		int rows = entityManager.createNativeQuery(INSERT_IF_ABSENT)
			.setParameter("eventId", eventId)
			.setParameter("processedAt",
					LocalDateTime.ofInstant(processedAt.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC))
			.executeUpdate();
		return rows == 1;
	}

}

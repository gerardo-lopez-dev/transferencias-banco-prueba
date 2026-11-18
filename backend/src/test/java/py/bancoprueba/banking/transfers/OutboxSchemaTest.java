package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;

/** The outbox table (transfers V3) and the notifications schema: CHECKs, primary keys, foreign key and history. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class OutboxSchemaTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void notificationsHasItsOwnHistoryAndItsTablesInItsOwnSchema() {
		List<String> versions = jdbc.queryForList(
				"SELECT version FROM notifications.flyway_schema_history WHERE success = 1 AND version IS NOT NULL ORDER BY installed_rank",
				String.class);
		assertThat(versions).containsExactly("1");
		for (String table : List.of("tbq_processed_events", "tbq_notifications")) {
			assertThat(tableCount("notifications", table)).as(table).isEqualTo(1);
			assertThat(tableCount("dbo", table)).as("dbo." + table).isZero();
		}
		assertThat(tableCount("transfers", "tbq_outbox")).isEqualTo(1);
		assertThat(tableCount("dbo", "flyway_schema_history")).isZero();
	}

	@Test
	void thePendingIndexHasTheCreatedAtColumnIncluded() {
		Integer included = jdbc.queryForObject("""
				SELECT COUNT(*) FROM sys.indexes i
				JOIN sys.index_columns ic ON ic.object_id = i.object_id AND ic.index_id = i.index_id
				JOIN sys.columns c ON c.object_id = ic.object_id AND c.column_id = ic.column_id
				WHERE i.name = 'ix_tbq_outbox_pending' AND ic.is_included_column = 1 AND c.name = 'created_at'
				""", Integer.class);
		assertThat(included).isEqualTo(1);
	}

	@Test
	@Transactional
	void anUnknownEventTypeIsRejected() {
		assertThatThrownBy(() -> insertEvent(UUID.randomUUID(), "TRANSFER_SENT", "PENDING"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_outbox_type");
	}

	@Test
	@Transactional
	void anUnknownStatusIsRejected() {
		assertThatThrownBy(() -> insertEvent(UUID.randomUUID(), "TRANSFER_COMPLETED", "DONE"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_outbox_status");
	}

	@Test
	@Transactional
	void everyTypeAndStatusOfTheDesignIsAcceptedAndAttemptsStartAtZero() {
		UUID id = UUID.randomUUID();
		insertEvent(id, "TRANSFER_COMPLETED", "PENDING");
		insertEvent(UUID.randomUUID(), "TRANSFER_REVERSED", "PUBLISHED");
		insertEvent(UUID.randomUUID(), "TRANSFER_COMPLETED", "FAILED");
		assertThat(jdbc.queryForObject("SELECT attempts FROM transfers.tbq_outbox WHERE id = ?", Integer.class,
				id.toString())).isZero();
	}

	@Test
	@Transactional
	void theEventIdIsThePrimaryKey() {
		UUID id = UUID.randomUUID();
		insertEvent(id, "TRANSFER_COMPLETED", "PENDING");
		assertThatThrownBy(() -> insertEvent(id, "TRANSFER_COMPLETED", "PENDING"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("pk_tbq_outbox");
	}

	@Test
	@Transactional
	void aProcessedEventIdCanBeRecordedOnlyOnce() {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO notifications.tbq_processed_events (event_id, processed_at) VALUES (?, SYSUTCDATETIME())",
				id.toString());
		assertThatThrownBy(() -> jdbc.update(
				"INSERT INTO notifications.tbq_processed_events (event_id, processed_at) VALUES (?, SYSUTCDATETIME())",
				id.toString())).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("pk_tbq_processed_events");
	}

	@Test
	@Transactional
	void aNotificationNeedsAnExistingCustomerAndATextOfAtMost200Characters() {
		assertThatThrownBy(() -> insertNotification(UUID.randomUUID(), "x"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_tbq_notifications_customer");
		insertNotification(ANA, "a".repeat(200));
		// SQL Server refuses to truncate: error 2628, not a constraint violation.
		assertThatThrownBy(() -> insertNotification(ANA, "a".repeat(201))).isInstanceOf(DataAccessException.class);
	}

	private void insertEvent(UUID id, String type, String status) {
		jdbc.update("""
				INSERT INTO transfers.tbq_outbox (id, aggregate_id, event_type, payload, status, next_attempt_at, created_at)
				VALUES (?, ?, ?, N'{}', ?, SYSUTCDATETIME(), SYSUTCDATETIME())
				""", id.toString(), UUID.randomUUID().toString(), type, status);
	}

	private void insertNotification(UUID customer, String message) {
		jdbc.update("""
				INSERT INTO notifications.tbq_notifications (id, customer_id, event_id, message, created_at)
				VALUES (?, ?, ?, ?, SYSUTCDATETIME())
				""", UUID.randomUUID().toString(), customer.toString(), UUID.randomUUID().toString(), message);
	}

	private int tableCount(String schema, String table) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
				Integer.class, schema, table);
	}

}

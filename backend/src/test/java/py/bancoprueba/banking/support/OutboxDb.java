package py.bancoprueba.banking.support;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import py.bancoprueba.banking.shared.events.TransferEventMessage;
import tools.jackson.databind.json.JsonMapper;

/**
 * The read-only questions the outbox and notification tests ask the database (committed data, so they never assert
 * global counts, only their own transfers), plus {@link #settleAll()}, which clears the events of OTHER tests.
 */
public final class OutboxDb {

	private final JdbcTemplate jdbc;

	private final JsonMapper json;

	public OutboxDb(JdbcTemplate jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/**
	 * Marks every waiting event as published, WITHOUT delivering it: the events that other tests left behind would
	 * otherwise be mixed into the batches of the relay tests. Only for tests that call the relay by hand.
	 */
	public void settleAll() {
		jdbc.update("UPDATE transfers.tbq_outbox SET status = 'PUBLISHED', published_at = SYSUTCDATETIME() WHERE status = 'PENDING'");
	}

	/** The events of a transfer, oldest first. */
	public List<Map<String, Object>> eventsOfTransfer(UUID transferId) {
		return jdbc.queryForList("SELECT * FROM transfers.tbq_outbox WHERE aggregate_id = ? ORDER BY created_at, event_type",
				transferId.toString());
	}

	/** The events whose payload names the account as the source: also finds the ones of a transfer that was rolled back. */
	public List<Map<String, Object>> eventsOfSourceAccount(UUID sourceAccountId) {
		return jdbc.queryForList(
				"SELECT * FROM transfers.tbq_outbox WHERE JSON_VALUE(payload, '$.sourceAccountId') = ? ORDER BY created_at",
				sourceAccountId.toString());
	}

	public Map<String, Object> event(UUID eventId) {
		return jdbc.queryForMap("SELECT * FROM transfers.tbq_outbox WHERE id = ?", eventId.toString());
	}

	/** The id of the only event of a transfer with that type. */
	public UUID eventId(UUID transferId, String type) {
		return UUID.fromString(jdbc.queryForObject(
				"SELECT CAST(id AS VARCHAR(36)) FROM transfers.tbq_outbox WHERE aggregate_id = ? AND event_type = ?",
				String.class, transferId.toString(), type));
	}

	public TransferEventMessage message(UUID eventId) {
		String payload = jdbc.queryForObject("SELECT payload FROM transfers.tbq_outbox WHERE id = ?", String.class,
				eventId.toString());
		return json.readValue(payload, TransferEventMessage.class);
	}

	public LocalDateTime nextAttemptAt(UUID eventId) {
		return jdbc.queryForObject("SELECT next_attempt_at FROM transfers.tbq_outbox WHERE id = ?", LocalDateTime.class,
				eventId.toString());
	}

	public int notifications(UUID customer) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications.tbq_notifications WHERE customer_id = ?",
				Integer.class, customer.toString());
	}

	public List<String> messages(UUID customer) {
		return jdbc.queryForList(
				"SELECT message FROM notifications.tbq_notifications WHERE customer_id = ? ORDER BY created_at, message",
				String.class, customer.toString());
	}

	public int processed(UUID eventId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications.tbq_processed_events WHERE event_id = ?",
				Integer.class, eventId.toString());
	}

	public int notificationsOfEvent(UUID eventId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM notifications.tbq_notifications WHERE event_id = ?",
				Integer.class, eventId.toString());
	}

}

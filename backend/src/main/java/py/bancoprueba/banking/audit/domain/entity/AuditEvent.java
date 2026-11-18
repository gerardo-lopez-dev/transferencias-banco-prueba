package py.bancoprueba.banking.audit.domain.entity;

import java.time.Instant;
import java.util.Objects;

import py.bancoprueba.banking.audit.domain.vo.AuditAction;

/**
 * An immutable audit fact. Fields are typed and there is no free-form map, so a secret (password,
 * token) has no place to slip in. Free-text fields are cut to the column length so a hostile value
 * can never make the insert fail and lose the event.
 *
 * @param occurredAt    UTC instant of the event
 * @param actor         the username involved (as informed, for failed logins), may be null
 * @param role          the actor's role, may be null
 * @param action        what happened
 * @param resource      what was acted on (for example {@code GET /api/v1/accounts}), may be null
 * @param result        outcome code such as OK, INVALID_CREDENTIALS or DENIED
 * @param ip            address of the connection (never taken from forwarding headers), may be null
 * @param correlationId request correlation id, may be null
 * @param detail        short free text without secrets, may be null
 */
public record AuditEvent(Instant occurredAt, String actor, String role, AuditAction action, String resource,
		String result, String ip, String correlationId, String detail) {

	static final int ACTOR_MAX = 50;

	static final int ROLE_MAX = 20;

	static final int RESOURCE_MAX = 200;

	static final int RESULT_MAX = 40;

	static final int IP_MAX = 45;

	static final int CORRELATION_ID_MAX = 64;

	static final int DETAIL_MAX = 500;

	public AuditEvent {
		Objects.requireNonNull(occurredAt, "occurredAt");
		Objects.requireNonNull(action, "action");
		Objects.requireNonNull(result, "result");
		actor = truncate(actor, ACTOR_MAX);
		role = truncate(role, ROLE_MAX);
		resource = truncate(resource, RESOURCE_MAX);
		result = truncate(result, RESULT_MAX);
		ip = truncate(ip, IP_MAX);
		correlationId = truncate(correlationId, CORRELATION_ID_MAX);
		detail = truncate(detail, DETAIL_MAX);
	}

	private static String truncate(String value, int max) {
		return value == null || value.length() <= max ? value : value.substring(0, max);
	}

}

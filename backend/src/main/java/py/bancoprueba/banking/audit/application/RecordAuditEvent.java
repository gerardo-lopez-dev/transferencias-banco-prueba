package py.bancoprueba.banking.audit.application;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.audit.domain.AuditAction;
import py.bancoprueba.banking.audit.domain.AuditEvent;
import py.bancoprueba.banking.audit.domain.AuditLog;
import py.bancoprueba.banking.shared.web.RequestContext;

/**
 * Use case: record an audit event. The time comes from the application clock, and the IP and the
 * correlation id from the current request, so callers do not know HTTP.
 */
@Service
public class RecordAuditEvent {

	private static final Logger log = LoggerFactory.getLogger(RecordAuditEvent.class);

	private final AuditLog auditLog;

	private final Clock clock;

	public RecordAuditEvent(AuditLog auditLog, Clock clock) {
		this.auditLog = auditLog;
		this.clock = clock;
	}

	/** Joins the caller's transaction: for successful business events, which commit or roll back with the operation. */
	@Transactional(propagation = Propagation.REQUIRED)
	public void record(AuditAction action, String actor, String role, String resource, String result) {
		append(action, actor, role, resource, result);
	}

	/** Own transaction: for failures and denials, which must survive a rollback of the caller. */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordIndependently(AuditAction action, String actor, String role, String resource, String result) {
		append(action, actor, role, resource, result);
	}

	private void append(AuditAction action, String actor, String role, String resource, String result) {
		AuditEvent event = new AuditEvent(clock.instant(), actor, role, action, resource, result,
				RequestContext.clientIp(), RequestContext.correlationId(), null);
		auditLog.append(event);
		log.debug("Audit event recorded: action={} result={}", action, result);
	}

}

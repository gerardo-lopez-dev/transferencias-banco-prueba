package py.bancoprueba.banking.audit.application.ports.input;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.audit.application.ports.output.AuditLogOutputPort;
import py.bancoprueba.banking.audit.application.ports.output.RequestMetadataOutputPort;
import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.entity.AuditEvent;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;

/**
 * Use case: record an audit event. The time comes from the application clock, and the IP and the
 * correlation id from the current request, so callers do not know HTTP.
 */
@Service
public class RecordAuditEventInputPort implements RecordAuditEventUseCase {

	private static final Logger log = LoggerFactory.getLogger(RecordAuditEventInputPort.class);

	private final AuditLogOutputPort auditLog;

	private final Clock clock;

	private final RequestMetadataOutputPort requestMetadata;

	public RecordAuditEventInputPort(AuditLogOutputPort auditLog, Clock clock,
			RequestMetadataOutputPort requestMetadata) {
		this.auditLog = auditLog;
		this.clock = clock;
		this.requestMetadata = requestMetadata;
	}

	/** Joins the caller's transaction: for successful business events, which commit or roll back with the operation. */
	@Override
	@Transactional(propagation = Propagation.REQUIRED)
	public void record(AuditAction action, String actor, String role, String resource, String result) {
		append(action, actor, role, resource, result);
	}

	/** Own transaction: for failures and denials, which must survive a rollback of the caller. */
	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordIndependently(AuditAction action, String actor, String role, String resource, String result) {
		append(action, actor, role, resource, result);
	}

	private void append(AuditAction action, String actor, String role, String resource, String result) {
		AuditEvent event = new AuditEvent(clock.instant(), actor, role, action, resource, result,
				requestMetadata.clientIp(), requestMetadata.correlationId(), null);
		auditLog.append(event);
		log.debug("Audit event recorded: action={} result={}", action, result);
	}

}

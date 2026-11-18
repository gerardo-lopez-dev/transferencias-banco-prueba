package py.bancoprueba.banking.audit.application.ports.output;

import py.bancoprueba.banking.audit.domain.entity.AuditEvent;

/** Outbound port: append-only storage of audit events. There is deliberately no update or delete. */
public interface AuditLogOutputPort {

	void append(AuditEvent event);

}

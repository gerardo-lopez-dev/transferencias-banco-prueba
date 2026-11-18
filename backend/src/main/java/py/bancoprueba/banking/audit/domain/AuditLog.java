package py.bancoprueba.banking.audit.domain;

/** Outbound port: append-only storage of audit events. There is deliberately no update or delete. */
public interface AuditLog {

	void append(AuditEvent event);

}

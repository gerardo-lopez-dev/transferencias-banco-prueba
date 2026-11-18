package py.bancoprueba.banking.audit.application.usecases;

import py.bancoprueba.banking.audit.domain.vo.AuditAction;

/** Use case: record an audit event. */
public interface RecordAuditEventUseCase {

	/** Joins the caller's transaction: for successful business events, which commit or roll back with the operation. */
	void record(AuditAction action, String actor, String role, String resource, String result);

	/** Own transaction: for failures and denials, which must survive a rollback of the caller. */
	void recordIndependently(AuditAction action, String actor, String role, String resource, String result);

}

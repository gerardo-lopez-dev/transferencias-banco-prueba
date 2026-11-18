package py.bancoprueba.banking.audit.framework.adapters.output.mssql.repository;

import org.springframework.data.repository.Repository;

import py.bancoprueba.banking.audit.framework.adapters.output.mssql.data.AuditLogData;

/** Insert-only: it exposes {@code save} and nothing else (the table rejects UPDATE and DELETE anyway). */
public interface AuditLogRepository extends Repository<AuditLogData, Long> {

	AuditLogData save(AuditLogData entity);

}

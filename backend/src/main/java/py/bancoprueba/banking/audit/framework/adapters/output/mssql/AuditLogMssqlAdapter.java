package py.bancoprueba.banking.audit.framework.adapters.output.mssql;

import org.springframework.stereotype.Component;

import py.bancoprueba.banking.audit.application.ports.output.AuditLogOutputPort;
import py.bancoprueba.banking.audit.domain.entity.AuditEvent;
import py.bancoprueba.banking.audit.framework.adapters.output.mssql.mappers.AuditLogMssqlMapper;
import py.bancoprueba.banking.audit.framework.adapters.output.mssql.repository.AuditLogRepository;

@Component
class AuditLogMssqlAdapter implements AuditLogOutputPort {

	private final AuditLogRepository repository;

	AuditLogMssqlAdapter(AuditLogRepository repository) {
		this.repository = repository;
	}

	@Override
	public void append(AuditEvent e) {
		repository.save(AuditLogMssqlMapper.toData(e));
	}

}

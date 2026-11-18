package py.bancoprueba.banking.audit.framework.adapters.output.mssql.mappers;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import py.bancoprueba.banking.audit.domain.entity.AuditEvent;
import py.bancoprueba.banking.audit.framework.adapters.output.mssql.data.AuditLogData;

/** Maps the domain {@link AuditEvent} to the persistence model ({@link AuditLogData}). */
public final class AuditLogMssqlMapper {

	private AuditLogMssqlMapper() {
	}

	public static AuditLogData toData(AuditEvent e) {
		LocalDateTime utc = LocalDateTime.ofInstant(e.occurredAt().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
		return new AuditLogData(utc, e.actor(), e.role(), e.action().name(), e.resource(), e.result(), e.ip(),
				e.correlationId(), e.detail());
	}

}

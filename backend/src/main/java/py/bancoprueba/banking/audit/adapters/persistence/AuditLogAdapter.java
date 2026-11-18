package py.bancoprueba.banking.audit.adapters.persistence;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Repository;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.audit.domain.AuditEvent;
import py.bancoprueba.banking.audit.domain.AuditLog;

@Repository
class AuditLogAdapter implements AuditLog {

	private final EntityManager entityManager;

	AuditLogAdapter(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	public void append(AuditEvent e) {
		LocalDateTime utc = LocalDateTime.ofInstant(e.occurredAt().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
		entityManager.persist(new AuditLogJpaEntity(utc, e.actor(), e.role(), e.action().name(), e.resource(),
				e.result(), e.ip(), e.correlationId(), e.detail()));
	}

}

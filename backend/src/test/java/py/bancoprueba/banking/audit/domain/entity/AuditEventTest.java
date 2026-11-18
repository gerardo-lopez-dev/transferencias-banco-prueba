package py.bancoprueba.banking.audit.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.audit.domain.vo.AuditAction;

class AuditEventTest {

	@Test
	void freeTextFieldsAreTruncatedToColumnLength() {
		AuditEvent event = new AuditEvent(Instant.now(), "a".repeat(80), "r".repeat(30), AuditAction.LOGIN_FAILED,
				"/".repeat(300), "x".repeat(60), "1".repeat(60), "c".repeat(90), "d".repeat(700));
		assertThat(event.actor()).hasSize(50);
		assertThat(event.role()).hasSize(20);
		assertThat(event.resource()).hasSize(200);
		assertThat(event.result()).hasSize(40);
		assertThat(event.ip()).hasSize(45);
		assertThat(event.correlationId()).hasSize(64);
		assertThat(event.detail()).hasSize(500);
	}

}

package py.bancoprueba.banking.audit.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.shared.framework.web.CorrelationId;
import py.bancoprueba.banking.shared.framework.web.RequestContext;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RecordAuditEventInputPortTest {

	@Autowired
	private RecordAuditEventUseCase recordAuditEvent;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Clock clock;

	@AfterEach
	void clearContext() {
		RequestContextHolder.resetRequestAttributes();
		MDC.clear();
	}

	private void enterRequest(String remoteAddr, String forwardedFor) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setRemoteAddr(remoteAddr);
		if (forwardedFor != null) {
			request.addHeader("X-Forwarded-For", forwardedFor);
			request.addHeader("Forwarded", "for=" + forwardedFor);
		}
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
	}

	private List<Map<String, Object>> rowsFor(String actor) {
		return jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE actor = ?", actor);
	}

	@Test
	void eventIsPersistedWithCorrelationIpAndUtcTime() {
		enterRequest("10.1.2.3", null);
		MDC.put(CorrelationId.MDC_KEY, "corr-abc-123");
		Instant before = clock.instant().minusSeconds(1);

		recordAuditEvent.record(AuditAction.LOGIN_SUCCEEDED, "persist-user", "CLIENTE", null, "OK");

		Map<String, Object> row = rowsFor("persist-user").get(0);
		assertThat(row.get("correlation_id")).isEqualTo("corr-abc-123");
		assertThat(row.get("ip")).isEqualTo("10.1.2.3");
		assertThat(row.get("action")).isEqualTo("LOGIN_SUCCEEDED");
		assertThat(row.get("role")).isEqualTo("CLIENTE");
		assertThat(row.get("result")).isEqualTo("OK");
		java.time.LocalDateTime occurredAt = ((java.sql.Timestamp) row.get("occurred_at")).toLocalDateTime();
		assertThat(occurredAt.toInstant(java.time.ZoneOffset.UTC)).isAfter(before);
	}

	@Test
	void recordIndependentlyPersists() {
		enterRequest("10.1.2.4", null);
		recordAuditEvent.recordIndependently(AuditAction.ACCESS_DENIED, "indep-user", "OPERADOR",
				"GET /api/v1/accounts", "DENIED");
		Map<String, Object> row = rowsFor("indep-user").get(0);
		assertThat(row.get("resource")).isEqualTo("GET /api/v1/accounts");
		assertThat(row.get("action")).isEqualTo("ACCESS_DENIED");
	}

	@Test
	void forwardedForHeaderDoesNotChangeTheStoredIp() {
		enterRequest("10.9.9.9", "1.2.3.4");
		recordAuditEvent.record(AuditAction.LOGIN_FAILED, "xff-user", null, null, "INVALID_CREDENTIALS");
		Object ip = rowsFor("xff-user").get(0).get("ip");
		assertThat(ip).isEqualTo("10.9.9.9").isNotEqualTo("1.2.3.4");
	}

	@Test
	void outsideARequestThereIsNoIpAndNoCorrelation() {
		// The test framework installs a mock request by default.
		RequestContextHolder.resetRequestAttributes();
		assertThat(RequestContext.clientIp()).isNull();
		assertThat(RequestContext.correlationId()).isNull();
		recordAuditEvent.record(AuditAction.LOGIN_FAILED, "norequest-user", null, null, "INVALID_CREDENTIALS");
		Map<String, Object> row = rowsFor("norequest-user").get(0);
		assertThat(row.get("ip")).isNull();
		assertThat(row.get("correlation_id")).isNull();
	}

}

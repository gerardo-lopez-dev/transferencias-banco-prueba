package py.bancoprueba.banking.audit.framework.adapters.output.mssql.data;

import java.time.LocalDateTime;

import org.hibernate.annotations.Nationalized;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Insert-only: no setters, and the table rejects UPDATE and DELETE anyway. */
@Entity
@Table(schema = "audit", name = "tbq_audit_log")
public class AuditLogData {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** UTC wall-clock time, matching the DATETIME2 column. */
	@Column(name = "occurred_at", nullable = false)
	private LocalDateTime occurredAt;

	@Nationalized
	@Column(length = 50)
	private String actor;

	@Nationalized
	@Column(length = 20)
	private String role;

	@Nationalized
	@Column(nullable = false, length = 40)
	private String action;

	@Nationalized
	@Column(length = 200)
	private String resource;

	@Nationalized
	@Column(nullable = false, length = 40)
	private String result;

	@Nationalized
	@Column(length = 45)
	private String ip;

	@Nationalized
	@Column(name = "correlation_id", length = 64)
	private String correlationId;

	@Nationalized
	@Column(length = 500)
	private String detail;

	protected AuditLogData() {
	}

	public AuditLogData(LocalDateTime occurredAt, String actor, String role, String action, String resource,
			String result, String ip, String correlationId, String detail) {
		this.occurredAt = occurredAt;
		this.actor = actor;
		this.role = role;
		this.action = action;
		this.resource = resource;
		this.result = result;
		this.ip = ip;
		this.correlationId = correlationId;
		this.detail = detail;
	}

}

package py.bancoprueba.banking.authentication.framework.adapters.output.mssql.data;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.Nationalized;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(schema = "authentication", name = "tbq_users")
public class UserData {

	@Id
	private UUID id;

	@Nationalized
	@Column(nullable = false, length = 50)
	private String username;

	@Nationalized
	@Column(name = "password_hash", nullable = false)
	private String passwordHash;

	@Nationalized
	@Column(nullable = false, length = 20)
	private String role;

	@Column(name = "customer_id")
	private UUID customerId;

	@Column(nullable = false)
	private boolean active;

	@Column(name = "failed_logins", nullable = false)
	private int failedLogins;

	/** UTC. */
	@Column(name = "locked_until")
	private LocalDateTime lockedUntil;

	protected UserData() {
	}

	public UUID getId() {
		return id;
	}

	public String getUsername() {
		return username;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public String getRole() {
		return role;
	}

	public UUID getCustomerId() {
		return customerId;
	}

	public boolean isActive() {
		return active;
	}

	public int getFailedLogins() {
		return failedLogins;
	}

	public LocalDateTime getLockedUntil() {
		return lockedUntil;
	}

}

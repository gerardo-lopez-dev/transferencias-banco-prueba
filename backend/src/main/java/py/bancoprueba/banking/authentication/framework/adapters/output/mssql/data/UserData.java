package py.bancoprueba.banking.authentication.framework.adapters.output.mssql.data;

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

}

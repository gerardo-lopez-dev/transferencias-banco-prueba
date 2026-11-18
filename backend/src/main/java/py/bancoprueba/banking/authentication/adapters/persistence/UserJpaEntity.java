package py.bancoprueba.banking.authentication.adapters.persistence;

import java.util.UUID;

import org.hibernate.annotations.Nationalized;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(schema = "authentication", name = "tbq_users")
class UserJpaEntity {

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

	protected UserJpaEntity() {
	}

	UUID getId() {
		return id;
	}

	String getUsername() {
		return username;
	}

	String getPasswordHash() {
		return passwordHash;
	}

	String getRole() {
		return role;
	}

	UUID getCustomerId() {
		return customerId;
	}

	boolean isActive() {
		return active;
	}

}

package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data;

import java.math.BigDecimal;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Row of {@code accounts.tbq_accounts}. The {@code version} (ROWVERSION) column is deliberately not
 * mapped: concurrent writers are serialized with a pessimistic row lock (D7), not with optimistic control.
 */
@Entity
@Table(schema = "accounts", name = "tbq_accounts")
public class AccountData {

	@Id
	private UUID id;

	@Column(name = "customer_id", nullable = false)
	private UUID customerId;

	@Column(name = "account_number", nullable = false, length = 20)
	private String accountNumber;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 3)
	private String currency;

	@Column(nullable = false, precision = 19, scale = 4)
	private BigDecimal balance;

	@Column(nullable = false, length = 10)
	private String status;

	protected AccountData() {
	}

	public UUID getId() {
		return id;
	}

	public UUID getCustomerId() {
		return customerId;
	}

	public String getAccountNumber() {
		return accountNumber;
	}

	public String getCurrency() {
		return currency;
	}

	public BigDecimal getBalance() {
		return balance;
	}

	public String getStatus() {
		return status;
	}

	public void setBalance(BigDecimal balance) {
		this.balance = balance;
	}

}

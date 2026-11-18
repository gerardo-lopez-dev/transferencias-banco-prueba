package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Nationalized;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Row of {@code accounts.tbq_ledger_entries}. {@link Immutable}: Hibernate never issues an UPDATE for it, and
 * the table also rejects UPDATE and DELETE with a trigger. This RFC only reads; the entries are written with
 * the transfers (EP-05).
 */
@Entity
@Immutable
@Table(schema = "accounts", name = "tbq_ledger_entries")
public class LedgerEntryData {

	@Id
	private UUID id;

	@Column(name = "account_id", nullable = false)
	private UUID accountId;

	@Column(nullable = false, length = 6)
	private String type;

	@Column(nullable = false, precision = 19, scale = 4)
	private BigDecimal amount;

	@Column(name = "balance_after", nullable = false, precision = 19, scale = 4)
	private BigDecimal balanceAfter;

	@Nationalized
	@Column(nullable = false, length = 140)
	private String description;

	@Column(name = "counterparty_account_id")
	private UUID counterpartyAccountId;

	/** UTC wall-clock time, matching the DATETIME2 column. */
	@Column(name = "occurred_at", nullable = false)
	private LocalDateTime occurredAt;

	protected LedgerEntryData() {
	}

	public UUID getId() {
		return id;
	}

	public UUID getAccountId() {
		return accountId;
	}

	public String getType() {
		return type;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public BigDecimal getBalanceAfter() {
		return balanceAfter;
	}

	public String getDescription() {
		return description;
	}

	public UUID getCounterpartyAccountId() {
		return counterpartyAccountId;
	}

	public LocalDateTime getOccurredAt() {
		return occurredAt;
	}

}

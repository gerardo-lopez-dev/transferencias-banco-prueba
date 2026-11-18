package py.bancoprueba.banking.support;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Customers and accounts that tests commit for themselves (fresh UUIDs and random numbers), plus the read-only
 * questions the transfer tests ask the database afterwards. Real transactions need real, committed rows: the
 * concurrency tests cannot run inside a test transaction that rolls back. Nothing here is ever deleted
 * (the ledger is append-only), so tests never assert global counts, only counts of their own customer and accounts.
 */
public final class CommittedAccounts {

	/** An account a test created: its id and its full number (never shown in a response). */
	public record Account(UUID id, String number) {
	}

	private final JdbcTemplate jdbc;

	private final LedgerFixtures fixtures;

	public CommittedAccounts(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		this.fixtures = new LedgerFixtures(jdbc);
	}

	public UUID customer() {
		return fixtures.customer();
	}

	public Account account(UUID customer, String currency, String balance) {
		return account(customer, currency, balance, "ACTIVE");
	}

	public Account account(UUID customer, String currency, String balance, String status) {
		String number = LedgerFixtures.randomNumber();
		return new Account(fixtures.account(customer, currency, number, balance, status), number);
	}

	public BigDecimal balance(Account account) {
		return fixtures.balance(account.id());
	}

	public int entries(Account account) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM accounts.tbq_ledger_entries WHERE account_id = ?",
				Integer.class, account.id().toString());
	}

	public int transfers(UUID customer) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_transfers WHERE customer_id = ?",
				Integer.class, customer.toString());
	}

	public int transfers(UUID customer, String status) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_transfers WHERE customer_id = ? AND status = ?",
				Integer.class, customer.toString(), status);
	}

	public int transfers(UUID customer, String status, String reason) {
		return jdbc.queryForObject(
				"SELECT COUNT(*) FROM transfers.tbq_transfers WHERE customer_id = ? AND status = ? AND rejection_reason = ?",
				Integer.class, customer.toString(), status, reason);
	}

	public int idempotencyKeys(UUID customer) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_idempotency_keys WHERE customer_id = ?",
				Integer.class, customer.toString());
	}

	/** What the customer has transferred in the currency, over any day (a test never spans days). */
	public BigDecimal dailyUsage(UUID customer, String currency) {
		return jdbc.queryForObject(
				"SELECT COALESCE(SUM(total), 0) FROM transfers.tbq_daily_usage WHERE customer_id = ? AND currency = ?",
				BigDecimal.class, customer.toString(), currency);
	}

	/** The sum of the COMPLETADA transfers: the independent check of {@link #dailyUsage} (D2). */
	public BigDecimal completedTotal(UUID customer, String currency) {
		return jdbc.queryForObject(
				"SELECT COALESCE(SUM(amount), 0) FROM transfers.tbq_transfers WHERE customer_id = ? AND currency = ? AND status = 'COMPLETADA'",
				BigDecimal.class, customer.toString(), currency);
	}

	public int auditEvents(String resource) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM audit.tbq_audit_log WHERE resource = ?", Integer.class, resource);
	}

	/** A CLIENTE user for the customer, with a random username (the password hash is a placeholder: nobody logs in). */
	public String user(UUID customer) {
		String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
		jdbc.update(
				"INSERT INTO authentication.tbq_users (id, username, password_hash, role, customer_id, active) VALUES (?, ?, 'x', 'CLIENTE', ?, 1)",
				UUID.randomUUID().toString(), username, customer.toString());
		return username;
	}

	/** The ledger entries of a transfer, oldest first (ties: debit first), with the columns the reversal tests compare. */
	public List<Map<String, Object>> entriesOfTransfer(UUID transferId) {
		return jdbc.queryForList(
				"SELECT id, account_id, type, amount, balance_after, description, counterparty_account_id, transfer_id, occurred_at FROM accounts.tbq_ledger_entries WHERE transfer_id = ? ORDER BY occurred_at, type DESC, id",
				transferId.toString());
	}

	public Map<String, Object> transferRow(UUID transferId) {
		return jdbc.queryForMap("SELECT * FROM transfers.tbq_transfers WHERE id = ?", transferId.toString());
	}

	/** The actions of the audit events of a resource (for example {@code transfer:<id>}), oldest first. */
	public List<String> auditActions(String resource) {
		return jdbc.queryForList("SELECT action FROM audit.tbq_audit_log WHERE resource = ? ORDER BY occurred_at, id",
				String.class, resource);
	}

}

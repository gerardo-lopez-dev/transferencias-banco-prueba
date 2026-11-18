package py.bancoprueba.banking.support;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Inserts accounts and ledger entries for a test. The ledger is append-only, so tests that need their own
 * data run in a transaction that rolls back (nothing is ever deleted) and use these helpers.
 */
public final class LedgerFixtures {

	private final JdbcTemplate jdbc;

	public LedgerFixtures(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** A new ACTIVE account of the customer with a random number. */
	public UUID account(UUID customerId, String currency) {
		UUID id = UUID.randomUUID();
		String number = String.valueOf(ThreadLocalRandom.current().nextLong(3_000_000_000L, 9_000_000_000L));
		jdbc.update(
				"INSERT INTO accounts.tbq_accounts (id, customer_id, account_number, currency, balance, status) VALUES (?, ?, ?, ?, 0, 'ACTIVE')",
				id.toString(), customerId.toString(), number, currency);
		return id;
	}

	public UUID entry(UUID accountId, String type, String amount, String balanceAfter, String description,
			UUID counterpartyId, LocalDateTime occurredAtUtc) {
		return entry(UUID.randomUUID(), accountId, type, amount, balanceAfter, description, counterpartyId,
				occurredAtUtc);
	}

	public UUID entry(UUID id, UUID accountId, String type, String amount, String balanceAfter, String description,
			UUID counterpartyId, LocalDateTime occurredAtUtc) {
		jdbc.update(
				"INSERT INTO accounts.tbq_ledger_entries (id, account_id, type, amount, balance_after, description, counterparty_account_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
				id.toString(), accountId.toString(), type, new BigDecimal(amount), new BigDecimal(balanceAfter),
				description, counterpartyId == null ? null : counterpartyId.toString(), occurredAtUtc);
		return id;
	}

}

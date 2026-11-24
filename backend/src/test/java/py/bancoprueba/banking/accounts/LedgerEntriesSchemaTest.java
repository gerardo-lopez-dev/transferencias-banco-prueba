package py.bancoprueba.banking.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.LedgerFixtures;

/** The ledger table, its constraints, its immutability and the coherence of its seed. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class LedgerEntriesSchemaTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	/** Other tests commit their own accounts (concurrency tests), so the seed invariants are checked on the seed only. */
	private static final String SEED_ACCOUNT_IDS = "('cccccccc-0000-0000-0000-000000000001', 'cccccccc-0000-0000-0000-000000000002', 'cccccccc-0000-0000-0000-000000000003', 'cccccccc-0000-0000-0000-000000000004', 'cccccccc-0000-0000-0000-000000000005')";

	private static final String SEED_ENTRY_SELECT = "SELECT * FROM accounts.tbq_ledger_entries WHERE id = 'eeeeeeee-0000-0000-0000-000000000001'";

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void tableLivesInTheAccountsSchema() {
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM sys.tables t JOIN sys.schemas s ON s.schema_id = t.schema_id WHERE s.name = 'accounts' AND t.name = 'tbq_ledger_entries'",
				Integer.class)).isEqualTo(1);
	}

	@Test
	void updateIsRejectedAndTheEntryDoesNotChange() {
		Map<String, Object> before = jdbc.queryForMap(SEED_ENTRY_SELECT);

		assertThatThrownBy(() -> jdbc.update(
				"UPDATE accounts.tbq_ledger_entries SET amount = 1 WHERE id = 'eeeeeeee-0000-0000-0000-000000000001'"))
			.hasMessageContaining("ledger entries are append-only");

		assertThat(jdbc.queryForMap(SEED_ENTRY_SELECT)).isEqualTo(before);
	}

	@Test
	void deleteIsRejectedAndTheEntryStays() {
		assertThatThrownBy(() -> jdbc.update(
				"DELETE FROM accounts.tbq_ledger_entries WHERE id = 'eeeeeeee-0000-0000-0000-000000000001'"))
			.hasMessageContaining("ledger entries are append-only");

		assertThat(jdbc.queryForList(SEED_ENTRY_SELECT)).hasSize(1);
	}

	@Test
	@Transactional
	void amountZeroIsRejected() {
		assertThatThrownBy(() -> insertEntry("0", "100")).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_ledger_entries_amount");
	}

	@Test
	@Transactional
	void negativeAmountIsRejected() {
		assertThatThrownBy(() -> insertEntry("-5", "100")).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_ledger_entries_amount");
	}

	@Test
	@Transactional
	void negativeBalanceAfterIsRejected() {
		assertThatThrownBy(() -> insertEntry("5", "-1")).isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_ledger_entries_balance");
	}

	@Test
	@Transactional
	void unknownTypeIsRejected() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID account = fixtures.account(ANA, "PYG");
		assertThatThrownBy(() -> fixtures.entry(account, "REFUND", "5", "5", "x", null, LocalDateTime.now()))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tbq_ledger_entries_type");
	}

	@Test
	@Transactional
	void unknownAccountIsRejected() {
		assertThatThrownBy(() -> new LedgerFixtures(jdbc).entry(UUID.randomUUID(), "CREDIT", "5", "5", "x", null,
				LocalDateTime.now()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void latestBalanceAfterOfEachAccountEqualsItsBalance() {
		List<Map<String, Object>> accounts = jdbc.queryForList("SELECT id, balance FROM accounts.tbq_accounts WHERE id IN " + SEED_ACCOUNT_IDS);
		assertThat(accounts).hasSize(5);
		for (Map<String, Object> account : accounts) {
			BigDecimal latest = jdbc.queryForObject(
					"SELECT TOP 1 balance_after FROM accounts.tbq_ledger_entries WHERE account_id = ? ORDER BY occurred_at DESC, id DESC",
					BigDecimal.class, account.get("id").toString());
			assertThat(latest).as("account %s", account.get("id")).isEqualByComparingTo((BigDecimal) account.get("balance"));
		}
	}

	@Test
	void everyBalanceAfterIsThePreviousOneMovedByTheAmount() {
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT account_id, type, amount, balance_after FROM accounts.tbq_ledger_entries WHERE account_id IN " + SEED_ACCOUNT_IDS + " ORDER BY account_id, occurred_at, id");
		assertThat(rows).isNotEmpty();
		Object currentAccount = null;
		BigDecimal balance = BigDecimal.ZERO;
		for (Map<String, Object> row : rows) {
			if (!row.get("account_id").equals(currentAccount)) {
				currentAccount = row.get("account_id");
				balance = BigDecimal.ZERO;
			}
			BigDecimal amount = (BigDecimal) row.get("amount");
			balance = "CREDIT".equals(row.get("type")) ? balance.add(amount) : balance.subtract(amount);
			assertThat((BigDecimal) row.get("balance_after")).as("account %s, %s of %s", currentAccount, row.get("type"), amount).isEqualByComparingTo(balance);
		}
	}

	@Test
	void seedHasEnoughEntriesForThePaginationDemo() {
		assertThat(count("cccccccc-0000-0000-0000-000000000001")).isGreaterThanOrEqualTo(25);
		assertThat(count("cccccccc-0000-0000-0000-000000000002")).isGreaterThan(1);
		assertThat(count("cccccccc-0000-0000-0000-000000000003")).isGreaterThan(1);
		assertThat(count("cccccccc-0000-0000-0000-000000000004")).isGreaterThan(1);
		assertThat(count("cccccccc-0000-0000-0000-000000000005")).isEqualTo(2);
	}

	@Test
	void seedAmountsRespectTheCurrencyScale() {
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM accounts.tbq_ledger_entries e JOIN accounts.tbq_accounts a ON a.id = e.account_id WHERE (a.currency = 'PYG' AND (e.amount <> ROUND(e.amount, 0) OR e.balance_after <> ROUND(e.balance_after, 0))) OR (a.currency = 'USD' AND (e.amount <> ROUND(e.amount, 2) OR e.balance_after <> ROUND(e.balance_after, 2)))",
				Integer.class)).isZero();
	}

	@Test
	void seedTransfersArePairedBetweenTheTwoCustomers() {
		// Every entry with a counterparty has a mirrored entry in the counterpart account, with the same amount and instant.
		assertThat(jdbc.queryForObject(
				"SELECT COUNT(*) FROM accounts.tbq_ledger_entries e WHERE e.account_id IN " + SEED_ACCOUNT_IDS + " AND e.counterparty_account_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM accounts.tbq_ledger_entries m WHERE m.account_id = e.counterparty_account_id AND m.counterparty_account_id = e.account_id AND m.amount = e.amount AND m.type <> e.type AND ABS(DATEDIFF(second, m.occurred_at, e.occurred_at)) <= 1)",
				Integer.class)).isZero();
	}

	private int count(String accountId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM accounts.tbq_ledger_entries WHERE account_id = ?",
				Integer.class, accountId);
	}

	private void insertEntry(String amount, String balanceAfter) {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		fixtures.entry(fixtures.account(ANA, "PYG"), "CREDIT", amount, balanceAfter, "x", null, LocalDateTime.now());
	}

}

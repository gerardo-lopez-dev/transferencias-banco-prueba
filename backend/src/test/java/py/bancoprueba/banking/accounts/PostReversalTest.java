package py.bancoprueba.banking.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PostingResult;
import py.bancoprueba.banking.support.LedgerFixtures;

/**
 * Counter-entries of a reversal (D5) against a real SQL Server. Each test rolls back, with its own accounts, because the
 * ledger is append-only.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PostReversalTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID CARLOS = UUID.fromString("22222222-2222-2222-2222-222222222222");

	@Autowired
	private PostTransferUseCase postTransfer;

	@Autowired
	private JdbcTemplate jdbc;

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	@Test
	@Transactional
	void theReversalReturnsTheMoneyWithTwoNewCounterEntriesAndTheSameTransferId() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "PYG", "500000");
		UUID transferId = UUID.randomUUID();
		postTransfer.post(source, destination, pyg("300000"), pyg("300000"), transferId, null);

		PostingResult reversal = postTransfer.postReversal(source, destination, pyg("300000"), pyg("300000"), transferId);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("1000000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("500000");
		assertThat(reversal.source().id()).isEqualTo(destination);
		assertThat(reversal.destination().id()).isEqualTo(source);
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT account_id, type, amount, balance_after, description, counterparty_account_id FROM accounts.tbq_ledger_entries WHERE transfer_id = ? ORDER BY occurred_at, type",
				transferId.toString());
		assertThat(rows).hasSize(4);
		// The debit of the reversal is on the original DESTINATION, the credit on the original SOURCE.
		Map<String, Object> debit = rowOf(rows, destination, "DEBIT");
		Map<String, Object> credit = rowOf(rows, source, "CREDIT");
		assertThat((BigDecimal) debit.get("amount")).isEqualByComparingTo("300000");
		assertThat((BigDecimal) debit.get("balance_after")).isEqualByComparingTo("500000");
		assertThat((String) debit.get("description")).matches("Reversa: Transferencia de \\*{4}\\d{4}");
		assertThat(debit.get("counterparty_account_id").toString()).isEqualToIgnoringCase(source.toString());
		assertThat((BigDecimal) credit.get("balance_after")).isEqualByComparingTo("1000000");
		assertThat((String) credit.get("description")).matches("Reversa: Transferencia a \\*{4}\\d{4}");
		assertThat(credit.get("counterparty_account_id").toString()).isEqualToIgnoringCase(destination.toString());
	}

	@Test
	@Transactional
	void theDestinationWithoutBalanceCannotReturnTheMoneyAndNothingChanges() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "PYG", "299999");

		assertThatThrownBy(() -> postTransfer.postReversal(source, destination, pyg("300000"), pyg("300000"), UUID.randomUUID()))
			.isInstanceOf(InsufficientFundsException.class);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("1000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("299999");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts.tbq_ledger_entries WHERE account_id IN (?, ?)",
				Integer.class, source.toString(), destination.toString())).isZero();
	}

	@Test
	@Transactional
	void anInactiveAccountDoesNotStopTheReversal() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.account(ANA, "PYG", LedgerFixtures.randomNumber(), "0", "INACTIVE");
		UUID destination = fixtures.account(CARLOS, "PYG", LedgerFixtures.randomNumber(), "300000", "INACTIVE");

		postTransfer.postReversal(source, destination, pyg("300000"), pyg("300000"), UUID.randomUUID());

		assertThat(fixtures.balance(source)).isEqualByComparingTo("300000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("0");
	}

	@Test
	@Transactional
	void usdKeepsItsScale() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "USD", "10.00");
		UUID destination = fixtures.accountWithBalance(CARLOS, "USD", "0.75");

		postTransfer.postReversal(source, destination, new Money(new BigDecimal("0.75"), Currency.USD), new Money(new BigDecimal("0.75"), Currency.USD), UUID.randomUUID());

		assertThat(fixtures.balance(source)).isEqualByComparingTo("10.75");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("0.00");
	}

	private static Map<String, Object> rowOf(List<Map<String, Object>> rows, UUID account, String type) {
		return rows.stream()
			.filter(row -> row.get("account_id").toString().equalsIgnoreCase(account.toString()) && type.equals(row.get("type"))
					&& String.valueOf(row.get("description")).startsWith("Reversa"))
			.findFirst()
			.orElseThrow();
	}

}

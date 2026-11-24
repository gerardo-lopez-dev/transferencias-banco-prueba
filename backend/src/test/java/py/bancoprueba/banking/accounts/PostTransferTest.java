package py.bancoprueba.banking.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.FindAccountByNumberUseCase;
import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;
import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PostingResult;
import py.bancoprueba.banking.support.LedgerFixtures;

/**
 * Posting of a transfer against a real SQL Server. The tests that write run in a transaction that rolls back, with
 * their own accounts, because the ledger is append-only and nothing can be deleted.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PostTransferTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID CARLOS = UUID.fromString("22222222-2222-2222-2222-222222222222");

	private static final UUID SEED_ACCOUNT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");

	@Autowired
	private PostTransferUseCase postTransfer;

	@Autowired
	private FindAccountByNumberUseCase findByNumber;

	@Autowired
	private AccountOutputPort accounts;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	@Test
	@Transactional
	void postingMovesTheMoneyAndWritesTwoChainedEntries() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "PYG", "500000");
		UUID transferId = UUID.randomUUID();

		PostingResult first = postTransfer.post(source, destination, pyg("300000"), pyg("300000"), transferId, "Alquiler");
		PostingResult second = postTransfer.post(source, destination, pyg("100000"), pyg("100000"), UUID.randomUUID(), null);

		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT account_id, type, amount, balance_after, description, counterparty_account_id, transfer_id FROM accounts.tbq_ledger_entries WHERE transfer_id = ? ORDER BY type",
				transferId.toString());
		assertThat(rows).hasSize(2);
		SoftAssertions.assertSoftly(softly -> {
			softly.assertThat(fixtures.balance(source)).isEqualByComparingTo("600000");
			softly.assertThat(fixtures.balance(destination)).isEqualByComparingTo("900000");
			softly.assertThat(first.source().balance()).isEqualTo(pyg("700000"));
			softly.assertThat(first.destination().balance()).isEqualTo(pyg("800000"));
			softly.assertThat(second.debit().balanceAfter()).isEqualTo(pyg("600000"));

			Map<String, Object> credit = rows.get(0);
			Map<String, Object> debit = rows.get(1);
			softly.assertThat(credit.get("type")).isEqualTo("CREDIT");
			softly.assertThat(credit.get("account_id").toString()).isEqualToIgnoringCase(destination.toString());
			softly.assertThat((BigDecimal) credit.get("balance_after")).isEqualByComparingTo("800000");
			softly.assertThat(credit.get("counterparty_account_id").toString()).isEqualToIgnoringCase(source.toString());
			softly.assertThat((String) credit.get("description")).startsWith("Transferencia de ****").endsWith(" · Alquiler");
			softly.assertThat(debit.get("type")).isEqualTo("DEBIT");
			softly.assertThat(debit.get("account_id").toString()).isEqualToIgnoringCase(source.toString());
			softly.assertThat((BigDecimal) debit.get("amount")).isEqualByComparingTo("300000");
			softly.assertThat((BigDecimal) debit.get("balance_after")).isEqualByComparingTo("700000");
			softly.assertThat(debit.get("counterparty_account_id").toString()).isEqualToIgnoringCase(destination.toString());
			softly.assertThat((String) debit.get("description")).startsWith("Transferencia a ****").endsWith(" · Alquiler");
		});
	}

	@Test
	@Transactional
	void usdKeepsItsScale() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "USD", "100.50");
		UUID destination = fixtures.accountWithBalance(CARLOS, "USD", "0");

		Money seventyFiveCents = new Money(new BigDecimal("0.75"), Currency.USD);
		postTransfer.post(source, destination, seventyFiveCents, seventyFiveCents, UUID.randomUUID(), null);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("99.75");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("0.75");
	}

	@Test
	@Transactional
	void crossCurrencyPostingWritesEachEntryInTheCurrencyOfItsAccount() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "USD", "10.00");
		UUID transferId = UUID.randomUUID();
		Money credit = new Money(new BigDecimal("50.00"), Currency.USD);

		PostingResult posting = postTransfer.post(source, destination, pyg("400000"), credit, transferId, null);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("600000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("60.00");
		assertThat(posting.debit().amount()).isEqualTo(pyg("400000"));
		assertThat(posting.debit().balanceAfter()).isEqualTo(pyg("600000"));
		assertThat(posting.credit().amount()).isEqualTo(credit);
		assertThat(posting.credit().balanceAfter()).isEqualTo(new Money(new BigDecimal("60.00"), Currency.USD));
		List<Map<String, Object>> rows = jdbc.queryForList(
				"SELECT type, amount, balance_after FROM accounts.tbq_ledger_entries WHERE transfer_id = ? ORDER BY type",
				transferId.toString());
		assertThat(rows).hasSize(2);
		assertThat((BigDecimal) rows.get(0).get("amount")).isEqualByComparingTo("50.00");
		assertThat((BigDecimal) rows.get(0).get("balance_after")).isEqualByComparingTo("60.00");
		assertThat((BigDecimal) rows.get(1).get("amount")).isEqualByComparingTo("400000");
		assertThat((BigDecimal) rows.get(1).get("balance_after")).isEqualByComparingTo("600000");
	}

	@Test
	@Transactional
	void crossCurrencyReversalGivesBackWhatEachSideMoved() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "USD", "10.00");
		Money credit = new Money(new BigDecimal("50.00"), Currency.USD);
		UUID transferId = UUID.randomUUID();
		postTransfer.post(source, destination, pyg("400000"), credit, transferId, null);

		postTransfer.postReversal(source, destination, pyg("400000"), credit, transferId);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("1000000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("10.00");
	}

	@Test
	@Transactional
	void aCreditInTheWrongCurrencyChangesNothing() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "USD", "10.00");
		UUID transferId = UUID.randomUUID();

		// The destination is USD but the credit is PYG: whoever calls must convert first.
		assertThatThrownBy(() -> postTransfer.post(source, destination, pyg("400000"), pyg("400000"), transferId, null))
			.isInstanceOf(CurrencyMismatchException.class);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("1000000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("10.00");
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM accounts.tbq_ledger_entries WHERE transfer_id = ?",
				Integer.class, transferId.toString())).isZero();
	}

	@Test
	@Transactional
	void insufficientFundsChangesNothing() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000");
		UUID destination = fixtures.accountWithBalance(CARLOS, "PYG", "50");

		assertThatThrownBy(() -> postTransfer.post(source, destination, pyg("1001"), pyg("1001"), UUID.randomUUID(), null))
			.isInstanceOf(InsufficientFundsException.class);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("1000");
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("50");
		assertThat(entryCount(source) + entryCount(destination)).isZero();
	}

	@Test
	@Transactional
	void theWholeBalanceCanBeTransferred() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000");
		UUID destination = fixtures.account(CARLOS, "PYG");

		postTransfer.post(source, destination, pyg("1000"), pyg("1000"), UUID.randomUUID(), null);

		assertThat(fixtures.balance(source)).isZero();
		assertThat(fixtures.balance(destination)).isEqualByComparingTo("1000");
	}

	@Test
	@Transactional
	void currencyMismatchChangesNothing() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000");
		UUID destination = fixtures.account(CARLOS, "USD");

		Money oneDollar = new Money(new BigDecimal("1.00"), Currency.USD);
		assertThatThrownBy(() -> postTransfer.post(source, destination, oneDollar, oneDollar, UUID.randomUUID(), null))
			.isInstanceOf(CurrencyMismatchException.class);
		assertThatThrownBy(() -> postTransfer.post(source, destination, pyg("5"), pyg("5"), UUID.randomUUID(), null))
			.isInstanceOf(CurrencyMismatchException.class);

		assertThat(fixtures.balance(source)).isEqualByComparingTo("1000");
		assertThat(entryCount(source) + entryCount(destination)).isZero();
	}

	@Test
	@Transactional
	void unknownAccountIsNotFound() {
		UUID source = new LedgerFixtures(jdbc).accountWithBalance(ANA, "PYG", "1000");

		assertThatThrownBy(() -> postTransfer.post(source, UUID.randomUUID(), pyg("5"), pyg("5"), UUID.randomUUID(), null))
			.isInstanceOf(AccountNotFoundException.class);
	}

	@Test
	@Transactional
	void sameAccountAndZeroAmountAreProgrammingErrors() {
		UUID source = new LedgerFixtures(jdbc).accountWithBalance(ANA, "PYG", "1000");
		UUID other = new LedgerFixtures(jdbc).account(CARLOS, "PYG");

		assertThatThrownBy(() -> postTransfer.post(source, source, pyg("5"), pyg("5"), UUID.randomUUID(), null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> postTransfer.post(source, other, pyg("0"), pyg("0"), UUID.randomUUID(), null))
			.isInstanceOf(py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException.class);
	}

	@Test
	@Transactional
	void theBalanceIsReadAgainUnderTheLockNotTakenFromMemory() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "1000");
		UUID destination = fixtures.account(CARLOS, "PYG");
		// The account is loaded (and cached by the persistence context) with 1000...
		assertThat(accounts.findById(source).orElseThrow().balance()).isEqualTo(pyg("1000"));
		// ...and somebody else changes it before this transaction takes the lock.
		jdbc.update("UPDATE accounts.tbq_accounts SET balance = 10 WHERE id = ?", source.toString());

		assertThatThrownBy(() -> postTransfer.post(source, destination, pyg("500"), pyg("500"), UUID.randomUUID(), null))
			.isInstanceOf(InsufficientFundsException.class);
		assertThat(fixtures.balance(source)).isEqualByComparingTo("10");
	}

	@Test
	@Transactional
	void businessRejectionsDoNotMarkTheCallersTransactionForRollbackButOtherErrorsDo() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.accountWithBalance(ANA, "PYG", "10");
		UUID destination = fixtures.account(CARLOS, "PYG");
		TransactionTemplate inCallerTransaction = new TransactionTemplate(transactionManager);

		boolean markedAfterInsufficientFunds = inCallerTransaction.execute(status -> {
			try {
				postTransfer.post(source, destination, pyg("11"), pyg("11"), UUID.randomUUID(), null);
			}
			catch (InsufficientFundsException expected) {
				// the caller records the rejection and keeps going
			}
			return ((DefaultTransactionStatus) status).isGlobalRollbackOnly();
		});
		assertThat(markedAfterInsufficientFunds).isFalse();

		boolean markedAfterUnexpectedError = inCallerTransaction.execute(status -> {
			try {
				postTransfer.post(source, UUID.randomUUID(), pyg("1"), pyg("1"), UUID.randomUUID(), null);
			}
			catch (AccountNotFoundException expected) {
				// control: an unexpected exception does mark the transaction
			}
			return ((DefaultTransactionStatus) status).isGlobalRollbackOnly();
		});
		assertThat(markedAfterUnexpectedError).isTrue();
	}

	@Test
	void theRowLockIsHeldUntilTheTransactionEnds() throws Exception {
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		try {
			// Transaction 1 locks a seed account and does not change it (nothing to clean up afterwards).
			Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
				accounts.lockInOrder(List.of(SEED_ACCOUNT));
				locked.countDown();
				await(release);
			}));
			assertThat(locked.await(30, TimeUnit.SECONDS)).isTrue();

			// Transaction 2 asks for the same lock without waiting: SQL Server answers 1222 (lock request timeout).
			Future<Throwable> contender = executor.submit(() -> tx.execute(status -> {
				try {
					jdbc.queryForObject(
							"SELECT balance FROM accounts.tbq_accounts WITH (UPDLOCK, ROWLOCK, NOWAIT) WHERE id = ?",
							BigDecimal.class, SEED_ACCOUNT.toString());
					return null;
				}
				catch (Throwable e) {
					return e;
				}
			}));
			assertThat(contender.get(30, TimeUnit.SECONDS)).isNotNull().hasMessageContaining("1222");

			release.countDown();
			holder.get(30, TimeUnit.SECONDS);

			// Once the first transaction ends, the same request gets the row.
			BigDecimal balance = tx.execute(status -> jdbc.queryForObject(
					"SELECT balance FROM accounts.tbq_accounts WITH (UPDLOCK, ROWLOCK, NOWAIT) WHERE id = ?",
					BigDecimal.class, SEED_ACCOUNT.toString()));
			assertThat(balance).isNotNull();
		}
		finally {
			release.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	@Transactional(readOnly = true)
	void findsADestinationByItsFullNumberWithoutExposingMoreThanTheSummary() {
		Optional<AccountSummary> found = findByNumber.find(new AccountNumber("2000008765"));

		assertThat(found).isPresent();
		assertThat(found.orElseThrow().currency()).isEqualTo(Currency.USD);
		assertThat(found.orElseThrow().number().value()).isEqualTo("2000008765");
		assertThat(findByNumber.find(new AccountNumber("2000004321")).orElseThrow().isActive()).isTrue();
		assertThat(findByNumber.find(new AccountNumber("9999999999"))).isEmpty();
	}

	@Test
	@Transactional(readOnly = true)
	void anInactiveDestinationIsReportedAsInactive() {
		AccountSummary inactive = jdbc.queryForList("SELECT account_number FROM accounts.tbq_accounts WHERE status = 'INACTIVE'", String.class)
			.stream()
			.findFirst()
			.flatMap(number -> findByNumber.find(new AccountNumber(number)))
			.orElseThrow();
		assertThat(inactive.status()).isEqualTo(AccountStatus.INACTIVE);
		assertThat(inactive.isActive()).isFalse();
	}

	private int entryCount(UUID accountId) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM accounts.tbq_ledger_entries WHERE account_id = ?",
				Integer.class, accountId.toString());
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}

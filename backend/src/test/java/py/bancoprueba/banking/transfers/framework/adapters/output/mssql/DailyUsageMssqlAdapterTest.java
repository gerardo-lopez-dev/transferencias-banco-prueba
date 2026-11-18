package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.application.ports.output.DailyUsageOutputPort;

/** The daily usage lock against a real SQL Server. Each test uses its own random customer, so nothing collides. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DailyUsageMssqlAdapterTest {

	private static final LocalDate DAY = LocalDate.of(2026, 11, 18);

	@Autowired
	private DailyUsageOutputPort usage;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	@Test
	@Transactional
	void lockingADayWithoutRowCreatesItWithZero() {
		UUID customer = UUID.randomUUID();

		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY)).isEqualTo(pyg("0"));

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_daily_usage WHERE customer_id = ?",
				Integer.class, customer.toString())).isEqualTo(1);
	}

	@Test
	@Transactional
	void addAccumulatesAndTheNextLockSeesIt() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);

		usage.add(customer, Currency.PYG, DAY, pyg("1500000"));
		usage.add(customer, Currency.PYG, DAY, pyg("500000"));

		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY)).isEqualTo(pyg("2000000"));
	}

	@Test
	@Transactional
	void eachCurrencyAndEachDayHasItsOwnTotal() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);
		usage.add(customer, Currency.PYG, DAY, pyg("100"));

		Money usd = usage.lockForUpdate(customer, Currency.USD, DAY);
		assertThat(usd.amount().toPlainString()).isEqualTo("0.00");
		usage.add(customer, Currency.USD, DAY, new Money(new BigDecimal("10.25"), Currency.USD));

		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY.plusDays(1))).isEqualTo(pyg("0"));
		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY)).isEqualTo(pyg("100"));
		assertThat(usage.lockForUpdate(customer, Currency.USD, DAY).amount().toPlainString()).isEqualTo("10.25");
		assertThat(usage.lockForUpdate(UUID.randomUUID(), Currency.PYG, DAY)).isEqualTo(pyg("0"));
	}

	@Test
	@Transactional
	void addWithoutLockingFirstFails() {
		assertThatThrownBy(() -> usage.add(UUID.randomUUID(), Currency.PYG, DAY, pyg("1")))
			.isInstanceOf(InvalidDataAccessApiUsageException.class)
			.hasRootCauseInstanceOf(IllegalStateException.class);
	}

	@Test
	@Transactional
	void addInAnotherCurrencyFails() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);

		assertThatThrownBy(() -> usage.add(customer, Currency.PYG, DAY, new Money(BigDecimal.ONE, Currency.USD)))
			.isInstanceOf(CurrencyMismatchException.class);
	}

	@Test
	void withoutATransactionNothingIsLocked() {
		assertThatThrownBy(() -> usage.lockForUpdate(UUID.randomUUID(), Currency.PYG, DAY))
			.isInstanceOf(IllegalTransactionStateException.class);
	}

	@Test
	void aSecondTransactionWaitsForTheFirstOneAndThenSeesItsTotal() throws Exception {
		UUID customer = UUID.randomUUID();
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		CountDownLatch firstHoldsTheLock = new CountDownLatch(1);
		CountDownLatch secondIsWaiting = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			// The day has no row yet: this also proves that two requests cannot both create it.
			Future<?> first = executor.submit(() -> tx.executeWithoutResult(status -> {
				usage.lockForUpdate(customer, Currency.PYG, DAY);
				usage.add(customer, Currency.PYG, DAY, pyg("700"));
				firstHoldsTheLock.countDown();
				await(secondIsWaiting);
			}));
			assertThat(firstHoldsTheLock.await(30, TimeUnit.SECONDS)).isTrue();

			Future<Money> second = executor.submit(() -> tx.execute(status -> usage.lockForUpdate(customer, Currency.PYG, DAY)));
			assertThatThrownBy(() -> second.get(1500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
			assertThat(second.isDone()).as("the second one waits while the first holds the lock").isFalse();

			secondIsWaiting.countDown();
			first.get(30, TimeUnit.SECONDS);
			assertThat(second.get(30, TimeUnit.SECONDS)).isEqualTo(pyg("700"));
		}
		finally {
			secondIsWaiting.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void aRolledBackTransactionLeavesNoUsage() {
		UUID customer = UUID.randomUUID();
		TransactionTemplate tx = new TransactionTemplate(transactionManager);

		tx.executeWithoutResult(status -> {
			usage.lockForUpdate(customer, Currency.PYG, DAY);
			usage.add(customer, Currency.PYG, DAY, pyg("999"));
			status.setRollbackOnly();
		});

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transfers.tbq_daily_usage WHERE customer_id = ?",
				Integer.class, customer.toString())).isZero();
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// ---- subtract (RFC-006: a reversal gives the limit back)

	@Test
	@Transactional
	void subtractTakesTheAmountOffTheDay() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);
		usage.add(customer, Currency.PYG, DAY, pyg("1500000"));

		usage.subtract(customer, Currency.PYG, DAY, pyg("1500000"));

		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY)).isEqualTo(pyg("0"));
	}

	@Test
	@Transactional
	void subtractOnlyTouchesTheGivenDay() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);
		usage.lockForUpdate(customer, Currency.PYG, DAY.plusDays(1));
		usage.add(customer, Currency.PYG, DAY, pyg("1000"));
		usage.add(customer, Currency.PYG, DAY.plusDays(1), pyg("700"));

		usage.subtract(customer, Currency.PYG, DAY, pyg("1000"));

		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY)).isEqualTo(pyg("0"));
		assertThat(usage.lockForUpdate(customer, Currency.PYG, DAY.plusDays(1))).isEqualTo(pyg("700"));
	}

	@Test
	@Transactional
	void theTotalCanNeverGoBelowZero() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);
		usage.add(customer, Currency.PYG, DAY, pyg("100"));

		assertThatThrownBy(() -> usage.subtract(customer, Currency.PYG, DAY, pyg("101")))
			.hasMessageContaining("ck_tbq_daily_usage_total");
	}

	@Test
	@Transactional
	void subtractingFromADayWithoutRowIsAnInconsistency() {
		assertThatThrownBy(() -> usage.subtract(UUID.randomUUID(), Currency.PYG, DAY, pyg("1")))
			.hasRootCauseInstanceOf(IllegalStateException.class);
	}

	@Test
	@Transactional
	void subtractRefusesAnotherCurrency() {
		UUID customer = UUID.randomUUID();
		usage.lockForUpdate(customer, Currency.PYG, DAY);

		assertThatThrownBy(() -> usage.subtract(customer, Currency.PYG, DAY, new Money(new BigDecimal("1.00"), Currency.USD)))
			.isInstanceOf(CurrencyMismatchException.class);
	}

}

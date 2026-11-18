package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.support.LedgerFixtures;
import py.bancoprueba.banking.transfers.application.ports.output.IdempotencyOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.IdempotencyOutputPort.InsertResult;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.IdempotencyRecord;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RequestFingerprint;

/**
 * The idempotency adapter against a real SQL Server. The tests with one transaction roll back; the one with two
 * concurrent transactions has to commit, so it uses a seed account as source and random customers and keys (the
 * transfers schema has no seed to disturb).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class IdempotencyMssqlAdapterTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final UUID SEED_SOURCE = UUID.fromString("cccccccc-0000-0000-0000-000000000001");

	private static final Instant NOW = Instant.parse("2026-11-18T10:15:30.123Z");

	@Autowired
	private IdempotencyOutputPort idempotency;

	@Autowired
	private TransferOutputPort transfers;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private static RequestFingerprint fingerprint(String amount) {
		return RequestFingerprint.of(SEED_SOURCE, "2000004321", new Money(new BigDecimal(amount), Currency.PYG), null);
	}

	private Transfer pendingTransfer(UUID source) {
		Transfer transfer = Transfer.pending(UUID.randomUUID(), ANA, source, null, "4321",
				new Money(new BigDecimal("100"), Currency.PYG), null, NOW);
		transfers.insert(transfer);
		return transfer;
	}

	private static IdempotencyRecord record(UUID customer, IdempotencyKey key, RequestFingerprint fingerprint, Transfer transfer) {
		return new IdempotencyRecord(customer, key, fingerprint, transfer.id(), NOW);
	}

	@Test
	@Transactional
	void insertsAKeyAndFindsItBack() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pendingTransfer(source);
		UUID customer = UUID.randomUUID();
		IdempotencyKey key = new IdempotencyKey(UUID.randomUUID());
		IdempotencyRecord record = record(customer, key, fingerprint("100"), transfer);

		assertThat(idempotency.insert(record)).isInstanceOf(InsertResult.Inserted.class);

		IdempotencyRecord found = idempotency.find(customer, key).orElseThrow();
		assertThat(found).isEqualTo(record);
		assertThat(found.matches(fingerprint("100"))).isTrue();
		assertThat(found.matches(fingerprint("101"))).isFalse();
	}

	@Test
	@Transactional
	void aDuplicateKeyIsAResultAndTheTransactionStaysUsable() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer first = pendingTransfer(source);
		Transfer second = pendingTransfer(source);
		UUID customer = UUID.randomUUID();
		IdempotencyKey key = new IdempotencyKey(UUID.randomUUID());
		idempotency.insert(record(customer, key, fingerprint("100"), first));

		InsertResult result = idempotency.insert(record(customer, key, fingerprint("999"), second));

		assertThat(result).isInstanceOf(InsertResult.AlreadyExists.class);
		// The original is untouched, and the same transaction can still read.
		assertThat(idempotency.find(customer, key).orElseThrow().transferId()).isEqualTo(first.id());
		assertThat(idempotency.find(customer, key).orElseThrow().matches(fingerprint("100"))).isTrue();
	}

	@Test
	@Transactional
	void theKeyIsPerCustomer() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pendingTransfer(source);
		IdempotencyKey key = new IdempotencyKey(UUID.randomUUID());
		UUID customerA = UUID.randomUUID();
		UUID customerB = UUID.randomUUID();

		assertThat(idempotency.insert(record(customerA, key, fingerprint("100"), transfer)))
			.isInstanceOf(InsertResult.Inserted.class);
		assertThat(idempotency.insert(record(customerB, key, fingerprint("100"), transfer)))
			.isInstanceOf(InsertResult.Inserted.class);
		assertThat(idempotency.find(UUID.randomUUID(), key)).isEmpty();
	}

	@Test
	@Transactional
	void anUnknownKeyIsEmpty() {
		assertThat(idempotency.find(UUID.randomUUID(), new IdempotencyKey(UUID.randomUUID()))).isEmpty();
	}

	@Test
	void insertNeedsATransaction() {
		Transfer unsaved = Transfer.pending(UUID.randomUUID(), ANA, SEED_SOURCE, null, "4321",
				new Money(new BigDecimal("100"), Currency.PYG), null, NOW);
		assertThatThrownBy(() -> idempotency.insert(record(UUID.randomUUID(), new IdempotencyKey(UUID.randomUUID()),
				fingerprint("100"), unsaved))).isInstanceOf(IllegalTransactionStateException.class);
	}

	@Test
	void theSecondRequestWithTheSameKeyWaitsGetsAlreadyExistsAndAfterRollbackReadsTheFirstOne() throws Exception {
		UUID customer = UUID.randomUUID();
		IdempotencyKey key = new IdempotencyKey(UUID.randomUUID());
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		CountDownLatch firstHoldsTheKey = new CountDownLatch(1);
		CountDownLatch commitFirst = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		UUID[] transferIds = new UUID[2];
		try {
			Future<?> first = executor.submit(() -> tx.executeWithoutResult(status -> {
				Transfer transfer = pendingTransfer(SEED_SOURCE);
				transferIds[0] = transfer.id();
				assertThat(idempotency.insert(record(customer, key, fingerprint("100"), transfer)))
					.isInstanceOf(InsertResult.Inserted.class);
				firstHoldsTheKey.countDown();
				await(commitFirst);
			}));
			assertThat(firstHoldsTheKey.await(30, TimeUnit.SECONDS)).isTrue();

			Future<InsertResult> second = executor.submit(() -> tx.execute(status -> {
				Transfer transfer = pendingTransfer(SEED_SOURCE);
				transferIds[1] = transfer.id();
				InsertResult result = idempotency.insert(record(customer, key, fingerprint("100"), transfer));
				// The contract: on AlreadyExists the caller rolls back its own work.
				status.setRollbackOnly();
				return result;
			}));
			assertThatThrownBy(() -> second.get(1500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);

			commitFirst.countDown();
			first.get(30, TimeUnit.SECONDS);
			assertThat(second.get(30, TimeUnit.SECONDS)).isInstanceOf(InsertResult.AlreadyExists.class);

			// A new read-only transaction sees the first request's key, and the second one's transfer is gone.
			TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
			readOnly.setReadOnly(true);
			IdempotencyRecord found = readOnly.execute(status -> idempotency.find(customer, key).orElseThrow());
			assertThat(found.transferId()).isEqualTo(transferIds[0]);
			assertThat(transfers.findById(transferIds[0])).isPresent();
			assertThat(transfers.findById(transferIds[1])).isEmpty();
		}
		finally {
			commitFirst.countDown();
			executor.shutdownNow();
		}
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

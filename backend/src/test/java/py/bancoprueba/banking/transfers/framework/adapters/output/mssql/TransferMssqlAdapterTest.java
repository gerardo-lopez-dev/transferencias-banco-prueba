package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.support.LedgerFixtures;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.RateSide;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/** The transfer adapter against a real SQL Server: insert, then update the outcome. Rolls back at the end of each test. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class TransferMssqlAdapterTest {

	private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final Instant CREATED = Instant.parse("2026-11-18T10:15:30.123Z");

	@Autowired
	private TransferOutputPort transfers;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private Transfer pending(UUID source, String description) {
		return Transfer.pending(UUID.randomUUID(), ANA, source, null, "4321",
				new Money(new BigDecimal("1500000"), Currency.PYG), description, CREATED);
	}

	@Test
	void insertsAPendingTransferAndReadsItBack() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pending(source, "Alquiler de noviembre ñandú");

		transfers.insert(transfer);
		entityManager.clear();

		assertThat(transfers.findById(transfer.id())).contains(transfer);
		Map<String, Object> row = jdbc.queryForMap("SELECT * FROM transfers.tbq_transfers WHERE id = ?", transfer.id().toString());
		assertThat(row.get("status")).isEqualTo("PENDIENTE");
		assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("1500000");
		assertThat(row.get("destination_last4")).isEqualTo("4321");
		assertThat(row.get("destination_account_id")).isNull();
	}

	@Test
	void updatesTheOutcomeToCompleted() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pending(source, null);
		transfers.insert(transfer);
		Instant done = Instant.parse("2026-11-18T10:15:31.456Z");

		transfers.update(transfer.complete(done));
		entityManager.clear();

		Transfer stored = transfers.findById(transfer.id()).orElseThrow();
		assertThat(stored.status()).isEqualTo(TransferStatus.COMPLETADA);
		assertThat(stored.completedAt()).isEqualTo(done);
		assertThat(stored.rejectionReason()).isNull();
		assertThat(stored.description()).isNull();
	}

	@Test
	void updatesTheOutcomeToRejectedWithItsReason() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pending(source, "x");
		transfers.insert(transfer);

		transfers.update(transfer.reject(RejectionReason.DAILY_LIMIT_EXCEEDED));
		entityManager.clear();

		Transfer stored = transfers.findById(transfer.id()).orElseThrow();
		assertThat(stored.status()).isEqualTo(TransferStatus.RECHAZADA);
		assertThat(stored.rejectionReason()).isEqualTo(RejectionReason.DAILY_LIMIT_EXCEEDED);
		assertThat(stored.completedAt()).isNull();
		assertThat(jdbc.queryForObject("SELECT rejection_reason FROM transfers.tbq_transfers WHERE id = ?", String.class,
				transfer.id().toString())).isEqualTo("DAILY_LIMIT_EXCEEDED");
	}

	@Test
	void usdKeepsItsScaleAndTheDestinationAccountIsStored() {
		LedgerFixtures fixtures = new LedgerFixtures(jdbc);
		UUID source = fixtures.account(ANA, "USD");
		UUID destination = fixtures.account(ANA, "USD");
		Transfer transfer = Transfer.pending(UUID.randomUUID(), ANA, source, destination, "0007",
				new Money(new BigDecimal("12.5"), Currency.USD), null, CREATED);

		transfers.insert(transfer);
		entityManager.clear();

		Transfer stored = transfers.findById(transfer.id()).orElseThrow();
		assertThat(stored.amount().amount().toPlainString()).isEqualTo("12.50");
		assertThat(stored.destinationAccountId()).isEqualTo(destination);
		assertThat(stored.destinationLast4()).isEqualTo("0007");
	}

	@Test
	void aConvertedTransferIsStoredAndReadBackWithItsConversion() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pending(source, null);
		transfers.insert(transfer);
		Conversion conversion = new Conversion(UUID.fromString("dddddddd-0000-0000-0000-000000000001"),
				new BigDecimal("7400.000000"), RateSide.SELL, new Money(new BigDecimal("202.70"), Currency.USD));

		transfers.update(transfer.complete(Instant.parse("2026-11-18T10:15:31.456Z"), conversion));
		entityManager.clear();

		Transfer stored = transfers.findById(transfer.id()).orElseThrow();
		assertThat(stored.conversion()).isEqualTo(conversion);
		assertThat(stored.credited()).isEqualTo(new Money(new BigDecimal("202.70"), Currency.USD));
		Map<String, Object> row = jdbc.queryForMap("SELECT * FROM transfers.tbq_transfers WHERE id = ?", transfer.id().toString());
		assertThat((BigDecimal) row.get("exchange_rate")).isEqualByComparingTo("7400");
		assertThat(row.get("rate_side")).isEqualTo("SELL");
		assertThat((BigDecimal) row.get("credited_amount")).isEqualByComparingTo("202.70");
		assertThat(row.get("credited_currency")).isEqualTo("USD");
	}

	@Test
	void anUnknownTransferIsEmptyAndCannotBeUpdated() {
		assertThat(transfers.findById(UUID.randomUUID())).isEmpty();
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		assertThatThrownBy(() -> transfers.update(pending(source, null).complete(CREATED)))
			.isInstanceOf(InvalidDataAccessApiUsageException.class)
			.hasRootCauseInstanceOf(IllegalStateException.class);
	}

	@Test
	void aReversalIsStoredWithItsDateOperatorAndReason() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer completed = pending(source, null).complete(Instant.parse("2026-11-18T10:15:31.456Z"));
		transfers.insert(completed);
		Instant reversedAt = Instant.parse("2026-11-18T12:00:00.789Z");

		transfers.update(completed.reverse(reversedAt, "operador1", "Error ñandú", Duration.ofHours(24)));
		entityManager.clear();

		Transfer stored = transfers.findById(completed.id()).orElseThrow();
		assertThat(stored.status()).isEqualTo(TransferStatus.REVERSADA);
		assertThat(stored.reversedAt()).isEqualTo(reversedAt);
		assertThat(stored.reversedBy()).isEqualTo("operador1");
		assertThat(stored.reversalReason()).isEqualTo("Error ñandú");
		assertThat(stored.completedAt()).isEqualTo(completed.completedAt());
	}

	@Test
	void lockByIdReadsTheTransferUnderTheLockAndFindsNothingForAnUnknownId() {
		UUID source = new LedgerFixtures(jdbc).account(ANA, "PYG");
		Transfer transfer = pending(source, null).complete(CREATED);
		transfers.insert(transfer);
		entityManager.clear();

		assertThat(transfers.lockById(transfer.id())).contains(transfer);
		assertThat(transfers.lockById(UUID.randomUUID())).isEmpty();
	}

	@Test
	void lockByIdNeedsATransaction() {
		TransactionTemplate outside = new TransactionTemplate(transactionManager);
		outside.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);

		assertThatThrownBy(() -> outside.executeWithoutResult(status -> transfers.lockById(UUID.randomUUID())))
			.isInstanceOf(IllegalTransactionStateException.class);
	}

}

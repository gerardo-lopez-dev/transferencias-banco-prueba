package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import io.micrometer.core.instrument.MeterRegistry;
import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.MutableClock;
import py.bancoprueba.banking.support.MutableClockConfiguration;
import py.bancoprueba.banking.support.OutboxDb;
import py.bancoprueba.banking.transfers.application.ports.output.TransferEventPublisher;
import py.bancoprueba.banking.transfers.application.usecases.RelayOutboxUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;
import tools.jackson.databind.json.JsonMapper;

/** RA4: the outbox meters move with the real relay against SQL Server. Counters are global: compare with the value before. */
@Import({ TestcontainersConfiguration.class, MutableClockConfiguration.class })
@SpringBootTest
class OutboxMetricsTest {

	@Autowired
	private RelayOutboxUseCase relay;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@MockitoSpyBean
	private TransferEventPublisher publisher;

	@Autowired
	private RelayPolicy policy;

	@Autowired
	private MutableClock clock;

	@Autowired
	private MeterRegistry registry;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper json;

	private CommittedAccounts db;

	private OutboxDb outbox;

	private UUID customer;

	private Account source;

	private Account destination;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		outbox = new OutboxDb(jdbc, json);
		outbox.settleAll();
		customer = db.customer();
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(db.customer(), "PYG", "0");
	}

	private void transfer() {
		transferMoney.transfer(new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()), source.id(),
				destination.number(), "1000", null));
	}

	private double count(String name) {
		var counter = registry.find(name).counter();
		return counter == null ? 0 : counter.count();
	}

	private double pending() {
		return registry.get("banking.outbox.pending").gauge().value();
	}

	@Test
	void thePendingGaugeCountsTheWaitingEventsAndPublishedMovesTheCounter() {
		double publishedBefore = count("banking.outbox.published");
		assertThat(pending()).isZero();
		transfer();
		transfer();
		assertThat(pending()).isEqualTo(2.0);

		relay.runOnce();

		assertThat(pending()).isZero();
		assertThat(count("banking.outbox.published") - publishedBefore).isEqualTo(2.0);
	}

	@Test
	void anEventThatRunsOutOfAttemptsMovesTheFailedCounterOnce() {
		double failedBefore = count("banking.outbox.failed");
		transfer();
		doThrow(new IllegalStateException("down")).when(publisher).publish(any());

		for (int attempt = 1; attempt <= policy.maxAttempts(); attempt++) {
			clock.advance(RelayPolicy.MAX_BACKOFF.plusSeconds(1));
			relay.runOnce();
			// only the last attempt turns it into a dead letter
			assertThat(count("banking.outbox.failed") - failedBefore).isEqualTo(attempt == policy.maxAttempts() ? 1.0 : 0.0);
		}
		assertThat(pending()).isZero();
	}

}

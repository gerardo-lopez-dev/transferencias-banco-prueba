package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.shared.events.TransferEventMessage;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.MutableClock;
import py.bancoprueba.banking.support.MutableClockConfiguration;
import py.bancoprueba.banking.support.OutboxDb;
import py.bancoprueba.banking.support.Parallel;
import py.bancoprueba.banking.transfers.application.ports.output.TransferEventPublisher;
import py.bancoprueba.banking.transfers.application.usecases.RelayOutboxUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;
import tools.jackson.databind.json.JsonMapper;

/**
 * The relay of the outbox (D3), called by hand ({@code runOnce}) with a clock the test moves. The events that other
 * tests left PENDING are cleared first ({@code settleAll}), so a batch holds only this test's events.
 */
@Import({ TestcontainersConfiguration.class, MutableClockConfiguration.class })
@SpringBootTest
class OutboxRelayTest {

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

	private UUID transfer() {
		TransferResult result = transferMoney.transfer(new TransferCommand(customer,
				new IdempotencyKey(UUID.randomUUID()), source.id(), destination.number(), "1000", null));
		UUID transferId = ((TransferResult.Completed) result).transfer().id();
		return outbox.eventId(transferId, "TRANSFER_COMPLETED");
	}

	private LocalDateTime utc(java.time.Instant instant) {
		return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
	}

	@Test
	void runOncePublishesThePendingEventAndMarksItPublished() {
		UUID eventId = transfer();

		assertThat(relay.runOnce()).isEqualTo(1);

		Map<String, Object> row = outbox.event(eventId);
		assertThat(row.get("status")).isEqualTo("PUBLISHED");
		assertThat(row.get("published_at")).isNotNull();
		assertThat(row.get("attempts")).isEqualTo(0);
		assertThat(row.get("last_error")).isNull();
		verify(publisher, times(1)).publish(any());
		// A published event is not taken again.
		assertThat(relay.runOnce()).isZero();
		verify(publisher, times(1)).publish(any());
	}

	@Test
	void twoFailuresWaitLongerEachTimeAndTheThirdAttemptPublishes() {
		UUID eventId = transfer();
		doThrow(new IllegalStateException("secret detail that must not be stored"))
			.doThrow(new IllegalStateException("again"))
			.doCallRealMethod()
			.when(publisher).publish(any());

		// 1st failure: attempts 1, waits base (2 s)
		java.time.Instant firstRun = clock.instant();
		assertThat(relay.runOnce()).isEqualTo(1);
		Map<String, Object> row = outbox.event(eventId);
		assertThat(row.get("status")).isEqualTo("PENDING");
		assertThat(row.get("attempts")).isEqualTo(1);
		assertThat(row.get("last_error")).isEqualTo("IllegalStateException");
		assertThat(outbox.nextAttemptAt(eventId)).isEqualTo(utc(firstRun.plus(policy.backoff(0))));

		// not due yet: nothing is taken
		assertThat(relay.runOnce()).isZero();

		// 2nd failure: attempts 2, waits twice as much
		clock.advance(policy.backoff(0));
		java.time.Instant secondRun = clock.instant();
		assertThat(relay.runOnce()).isEqualTo(1);
		row = outbox.event(eventId);
		assertThat(row.get("status")).isEqualTo("PENDING");
		assertThat(row.get("attempts")).isEqualTo(2);
		assertThat(outbox.nextAttemptAt(eventId)).isEqualTo(utc(secondRun.plus(policy.backoff(1))));
		assertThat(policy.backoff(1)).isEqualTo(policy.backoff(0).multipliedBy(2));

		// 3rd attempt works
		clock.advance(policy.backoff(1));
		assertThat(relay.runOnce()).isEqualTo(1);
		row = outbox.event(eventId);
		assertThat(row.get("status")).isEqualTo("PUBLISHED");
		assertThat(row.get("attempts")).isEqualTo(2);
		assertThat(row.get("published_at")).isNotNull();
		verify(publisher, times(3)).publish(any());
	}

	@Test
	void anEventThatAlwaysFailsEndsAsFailedAtMaxAttemptsAndIsNotTakenAgain() {
		UUID eventId = transfer();
		doThrow(new IllegalStateException("down")).when(publisher).publish(any());

		for (int attempt = 1; attempt <= policy.maxAttempts(); attempt++) {
			clock.advance(RelayPolicy.MAX_BACKOFF.plusSeconds(1));
			assertThat(relay.runOnce()).isEqualTo(1);
			assertThat(outbox.event(eventId).get("attempts")).isEqualTo(attempt);
		}

		Map<String, Object> row = outbox.event(eventId);
		assertThat(row.get("status")).isEqualTo("FAILED");
		assertThat(row.get("attempts")).isEqualTo(policy.maxAttempts());
		assertThat(row.get("last_error")).isEqualTo("IllegalStateException");
		assertThat(row.get("published_at")).isNull();
		clock.advance(Duration.ofHours(1));
		assertThat(relay.runOnce()).isZero();
		verify(publisher, times(policy.maxAttempts())).publish(any());
	}

	@Test
	void theBackoffDoublesAndStopsAtFiveMinutes() {
		assertThat(policy.backoff(0)).isEqualTo(policy.baseBackoff());
		assertThat(policy.backoff(2)).isEqualTo(policy.baseBackoff().multipliedBy(4));
		assertThat(policy.backoff(40)).isEqualTo(RelayPolicy.MAX_BACKOFF);
	}

	@Test
	void twoRelaysAtTheSameTimeNeverPublishTheSameEventTwice() {
		List<UUID> events = new ArrayList<>();
		for (int i = 0; i < 30; i++) {
			events.add(transfer());
		}
		Map<UUID, Integer> calls = new ConcurrentHashMap<>();
		doAnswer(invocation -> {
			TransferEventMessage message = invocation.getArgument(0);
			calls.merge(message.eventId(), 1, Integer::sum);
			Thread.sleep(10);
			return null;
		}).when(publisher).publish(any());

		List<Integer> handled = Parallel.together(2, i -> () -> relay.runOnce(), Duration.ofSeconds(60));
		// whatever the first two runs left (the batch is 20), a third and fourth run take
		while (relay.runOnce() > 0) {
			// drain
		}

		assertThat(handled.stream().mapToInt(Integer::intValue).sum()).isPositive();
		assertThat(calls.keySet()).containsExactlyInAnyOrderElementsOf(events);
		assertThat(calls.values()).containsOnly(1);
		for (UUID eventId : events) {
			assertThat(outbox.event(eventId).get("status")).isEqualTo("PUBLISHED");
		}
	}

}

package py.bancoprueba.banking.transfers.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.shared.events.TransferEventType;
import py.bancoprueba.banking.transfers.domain.vo.OutboxStatus;
import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;

class OutboxEventTest {

	private static final Instant NOW = Instant.parse("2026-11-18T15:00:00Z");

	private static final RelayPolicy POLICY = new RelayPolicy(20, 3, Duration.ofSeconds(2));

	private final Transfer completed = Transfer
		.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "4321",
				new Money(new BigDecimal("25.5"), Currency.USD), null, NOW.minusSeconds(1))
		.complete(NOW);

	private OutboxEvent event() {
		return OutboxEvent.transferCompleted(UUID.randomUUID(), completed, "****1234", "****4321");
	}

	@Test
	void aNewEventIsPendingAndDueAtOnce() {
		OutboxEvent event = event();

		assertThat(event.status()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.attempts()).isZero();
		assertThat(event.nextAttemptAt()).isEqualTo(NOW);
		assertThat(event.aggregateId()).isEqualTo(completed.id());
		assertThat(event.message().type()).isEqualTo(TransferEventType.TRANSFER_COMPLETED);
		assertThat(event.message().amount()).isEqualTo("25.50");
		assertThat(event.message().currency()).isEqualTo("USD");
		assertThat(event.message().eventId()).isEqualTo(event.id());
	}

	@Test
	void publishedKeepsTheAttemptsAndSetsTheDate() {
		OutboxEvent published = event().failedAttempt(NOW, "IllegalStateException", POLICY).published(NOW.plusSeconds(5));

		assertThat(published.status()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(published.attempts()).isEqualTo(1);
		assertThat(published.publishedAt()).isEqualTo(NOW.plusSeconds(5));
	}

	@Test
	void eachFailureWaitsTwiceAsLongAndTheLastOneIsFailed() {
		OutboxEvent first = event().failedAttempt(NOW, "IllegalStateException", POLICY);
		OutboxEvent second = first.failedAttempt(NOW, "IllegalStateException", POLICY);
		OutboxEvent third = second.failedAttempt(NOW, "IllegalStateException", POLICY);

		assertThat(first.status()).isEqualTo(OutboxStatus.PENDING);
		assertThat(first.nextAttemptAt()).isEqualTo(NOW.plusSeconds(2));
		assertThat(second.nextAttemptAt()).isEqualTo(NOW.plusSeconds(4));
		assertThat(second.attempts()).isEqualTo(2);
		assertThat(third.status()).isEqualTo(OutboxStatus.FAILED);
		assertThat(third.attempts()).isEqualTo(3);
		assertThat(third.lastError()).isEqualTo("IllegalStateException");
	}

	@Test
	void aTooLongErrorTypeIsCutToTheColumnSize() {
		assertThat(event().failedAttempt(NOW, "E".repeat(500), POLICY).lastError()).hasSize(200);
	}

	@Test
	void theEventIdMustMatchTheMessage() {
		OutboxEvent event = event();

		assertThatThrownBy(() -> new OutboxEvent(UUID.randomUUID(), event.aggregateId(), event.message(),
				OutboxStatus.PENDING, 0, NOW, null, NOW, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void thePolicyRefusesNonsense() {
		assertThatThrownBy(() -> new RelayPolicy(0, 3, Duration.ofSeconds(1))).isInstanceOf(RuntimeException.class);
		assertThatThrownBy(() -> new RelayPolicy(1, 0, Duration.ofSeconds(1))).isInstanceOf(RuntimeException.class);
		assertThatThrownBy(() -> new RelayPolicy(1, 1, Duration.ZERO)).isInstanceOf(RuntimeException.class);
	}

	@Test
	void theWaitStopsGrowingAtFiveMinutes() {
		assertThat(POLICY.backoff(7)).isEqualTo(Duration.ofSeconds(256));
		assertThat(POLICY.backoff(8)).isEqualTo(RelayPolicy.MAX_BACKOFF);
		assertThat(POLICY.backoff(100)).isEqualTo(RelayPolicy.MAX_BACKOFF);
	}

}

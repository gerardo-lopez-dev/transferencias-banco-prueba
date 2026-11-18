package py.bancoprueba.banking.notifications.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class NotificationTest {

	private static final UUID CUSTOMER = UUID.randomUUID();

	private static final UUID EVENT = UUID.randomUUID();

	private static final Instant NOW = Instant.parse("2026-11-18T15:00:00Z");

	@Test
	void theReceiverGetsTheAmountAndWhoSentIt() {
		Notification notice = Notification.received(CUSTOMER, EVENT, "PYG", "1500000", "****1234", NOW);

		assertThat(notice.message()).isEqualTo("Recibiste PYG 1.500.000 de ****1234.");
		assertThat(notice.customerId()).isEqualTo(CUSTOMER);
		assertThat(notice.eventId()).isEqualTo(EVENT);
		assertThat(notice.createdAt()).isEqualTo(NOW);
	}

	@Test
	void theSenderGetsTheAmountAndWhoReceivedIt() {
		assertThat(Notification.sent(CUSTOMER, EVENT, "PYG", "1500000", "****4321", NOW).message())
			.isEqualTo("Enviaste PYG 1.500.000 a ****4321.");
	}

	@Test
	void aReversalNamesBothAccounts() {
		assertThat(Notification.reversed(CUSTOMER, EVENT, "USD", "2500.00", "****1234", "****4321", NOW).message())
			.isEqualTo("Se reversó la transferencia de USD 2.500,00 entre ****1234 y ****4321.");
	}

	@Test
	void aMessageOver200CharactersIsRefused() {
		assertThatThrownBy(() -> new Notification(UUID.randomUUID(), CUSTOMER, EVENT, "a".repeat(201), NOW))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Notification(UUID.randomUUID(), CUSTOMER, EVENT, " ", NOW))
			.isInstanceOf(IllegalArgumentException.class);
	}

}

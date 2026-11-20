package py.bancoprueba.banking.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.application.usecases.FindAccountOwnersUseCase;
import py.bancoprueba.banking.notifications.application.usecases.HandleTransferEventUseCase;
import py.bancoprueba.banking.shared.events.TransferEventMessage;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.MutableClock;
import py.bancoprueba.banking.support.MutableClockConfiguration;
import py.bancoprueba.banking.support.OutboxDb;
import py.bancoprueba.banking.transfers.application.ports.output.TransferEventPublisher;
import py.bancoprueba.banking.transfers.application.usecases.RelayOutboxUseCase;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The idempotent consumer (D5), through the real relay and the real event bus, against SQL Server. Delivery is
 * at-least-once, so the same event can arrive twice; the effect must happen once.
 */
@Import({ TestcontainersConfiguration.class, MutableClockConfiguration.class })
@SpringBootTest
class NotificationsConsumerTest {

	@Autowired
	private HandleTransferEventUseCase handle;

	@Autowired
	private RelayOutboxUseCase relay;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	@MockitoSpyBean
	private TransferEventPublisher publisher;

	@MockitoSpyBean
	private FindAccountOwnersUseCase accountOwners;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private JsonMapper json;

	private CommittedAccounts db;

	private OutboxDb outbox;

	private UUID sender;

	private UUID receiver;

	private Account source;

	private Account destination;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		outbox = new OutboxDb(jdbc, json);
		outbox.settleAll();
		sender = db.customer();
		receiver = db.customer();
		source = db.account(sender, "PYG", "5000000");
		destination = db.account(receiver, "PYG", "0");
	}

	private UUID transfer(String amount) {
		TransferResult result = transferMoney.transfer(new TransferCommand(sender,
				new IdempotencyKey(UUID.randomUUID()), source.id(), destination.number(), amount, null));
		return ((TransferResult.Completed) result).transfer().id();
	}

	private static String last4(Account account) {
		return account.number().substring(account.number().length() - 4);
	}

	@Test
	void theSameEventDeliveredTwiceLeavesOneSetOfNoticesAndOneProcessedRow() {
		UUID eventId = outbox.eventId(transfer("1500000"), "TRANSFER_COMPLETED");
		TransferEventMessage message = outbox.message(eventId);

		handle.handle(message);
		handle.handle(message);

		assertThat(outbox.processed(eventId)).isEqualTo(1);
		assertThat(outbox.notificationsOfEvent(eventId)).isEqualTo(2);
		assertThat(outbox.messages(receiver))
			.containsExactly("Recibiste PYG 1.500.000 de ****" + last4(source) + ".");
		assertThat(outbox.messages(sender))
			.containsExactly("Enviaste PYG 1.500.000 a ****" + last4(destination) + ".");
	}

	@Test
	void theSameEventDeliveredAtTheSameTimeIsHandledOnce() throws Exception {
		UUID eventId = outbox.eventId(transfer("2000"), "TRANSFER_COMPLETED");
		TransferEventMessage message = outbox.message(eventId);

		py.bancoprueba.banking.support.Parallel.together(4, i -> () -> {
			handle.handle(message);
			return null;
		}, java.time.Duration.ofSeconds(60));

		assertThat(outbox.processed(eventId)).isEqualTo(1);
		assertThat(outbox.notificationsOfEvent(eventId)).isEqualTo(2);
	}

	@Test
	void aFailureAfterTheConsumerCommittedRepublishesTheEventAndTheEffectStaysSingle() {
		UUID eventId = outbox.eventId(transfer("1500000"), "TRANSFER_COMPLETED");
		// The consumer runs and commits (REQUIRES_NEW), and then the relay "crashes" before it marks PUBLISHED.
		doAnswer(invocation -> {
			invocation.callRealMethod();
			throw new IllegalStateException("crash after the consumer committed");
		}).doCallRealMethod().when(publisher).publish(any());

		assertThat(relay.runOnce()).isEqualTo(1);

		assertThat(outbox.event(eventId).get("status")).isEqualTo("PENDING");
		assertThat(outbox.event(eventId).get("attempts")).isEqualTo(1);
		assertThat(outbox.notificationsOfEvent(eventId)).isEqualTo(2);

		clock.advance(java.time.Duration.ofMinutes(10));
		assertThat(relay.runOnce()).isEqualTo(1);

		assertThat(outbox.event(eventId).get("status")).isEqualTo("PUBLISHED");
		verify(publisher, times(2)).publish(any());
		assertThat(outbox.processed(eventId)).isEqualTo(1);
		assertThat(outbox.notificationsOfEvent(eventId)).isEqualTo(2);
		assertThat(outbox.notifications(receiver)).isEqualTo(1);
		assertThat(outbox.notifications(sender)).isEqualTo(1);
	}

	@Test
	void aConsumerThatFailsLeavesNoProcessedMarkSoTheRetryDoesTheWork() {
		UUID eventId = outbox.eventId(transfer("1500000"), "TRANSFER_COMPLETED");
		TransferEventMessage message = outbox.message(eventId);
		// The mark is inserted first; the lookup of the owners then fails, so the whole transaction must roll back.
		doThrow(new IllegalStateException("db down")).when(accountOwners).find(any());

		assertThatThrownBy(() -> handle.handle(message)).isInstanceOf(IllegalStateException.class);

		// The mark and the notices are one transaction: neither exists, so the retry is not taken for a repetition.
		assertThat(outbox.processed(eventId)).isZero();
		assertThat(outbox.notificationsOfEvent(eventId)).isZero();

		reset(accountOwners);
		handle.handle(message);

		assertThat(outbox.processed(eventId)).isEqualTo(1);
		assertThat(outbox.notificationsOfEvent(eventId)).isEqualTo(2);
	}

	@Test
	void aReversalNotifiesBothCustomers() {
		UUID transferId = transfer("1500000");
		reverseTransfer.reverse(new ReverseTransferCommand(transferId, "operador1", null));

		assertThat(relay.runOnce()).isEqualTo(2);

		List<String> senderMessages = outbox.messages(sender);
		List<String> receiverMessages = outbox.messages(receiver);
		String reversed = "Se reversó la transferencia de PYG 1.500.000 entre ****" + last4(source) + " y ****"
				+ last4(destination) + ".";
		assertThat(senderMessages).contains(reversed).hasSize(2);
		assertThat(receiverMessages).contains(reversed).hasSize(2);
		Map<String, Object> reversedEvent = outbox.event(outbox.eventId(transferId, "TRANSFER_REVERSED"));
		assertThat(reversedEvent.get("status")).isEqualTo("PUBLISHED");
	}

	@Test
	void theNoticesNeverCarryAFullAccountNumber() {
		UUID transferId = transfer("1500000");
		relay.runOnce();

		assertThat(outbox.messages(sender)).noneMatch(m -> m.contains(source.number()) || m.contains(destination.number()));
		assertThat(outbox.messages(receiver)).noneMatch(m -> m.contains(source.number()) || m.contains(destination.number()));
		assertThat(outbox.eventsOfTransfer(transferId)).hasSize(1);
	}

	/** A transfer of PYG 1.500.000 to a dollar account of another customer: credits USD 202,70 at the seed rate. */
	private UUID crossCurrencyTransfer() {
		Account pesos = db.account(sender, "PYG", "5000000");
		Account dollars = db.account(receiver, "USD", "0.00");
		TransferResult result = transferMoney.transfer(new TransferCommand(sender,
				new IdempotencyKey(UUID.randomUUID()), pesos.id(), dollars.number(), "1500000", null));
		UUID transferId = ((TransferResult.Completed) result).transfer().id();
		crossSource = pesos;
		crossDestination = dollars;
		return transferId;
	}

	private Account crossSource;

	private Account crossDestination;

	@Test
	void aCrossCurrencyTransferNotifiesTheReceiverInDollarsAndTheSenderInPesos() {
		UUID eventId = outbox.eventId(crossCurrencyTransfer(), "TRANSFER_COMPLETED");
		TransferEventMessage message = outbox.message(eventId);
		assertThat(message.creditedAmount()).isEqualTo("202.70");
		assertThat(message.creditedCurrency()).isEqualTo("USD");

		handle.handle(message);

		assertThat(outbox.messages(receiver)).containsExactly("Recibiste USD 202,70 de ****" + last4(crossSource) + ".");
		assertThat(outbox.messages(sender)).containsExactly("Enviaste PYG 1.500.000 a ****" + last4(crossDestination) + ".");
	}

	@Test
	void aCrossCurrencyReversalNotifiesEachOwnerInTheCurrencyOfTheirAccount() {
		UUID transferId = crossCurrencyTransfer();
		reverseTransfer.reverse(new ReverseTransferCommand(transferId, "operador1", null));
		TransferEventMessage message = outbox.message(outbox.eventId(transferId, "TRANSFER_REVERSED"));

		handle.handle(message);

		String between = " entre ****" + last4(crossSource) + " y ****" + last4(crossDestination) + ".";
		assertThat(outbox.messages(sender)).containsExactly("Se reversó la transferencia de PYG 1.500.000" + between);
		assertThat(outbox.messages(receiver)).containsExactly("Se reversó la transferencia de USD 202,70" + between);
	}

	@Test
	void anEventSavedBeforeTheChangeWithoutTheCreditedFieldsProducesTheNoticeOfBefore() {
		UUID eventId = outbox.eventId(transfer("1500000"), "TRANSFER_COMPLETED");
		ObjectNode old = (ObjectNode) json.readTree(json.writeValueAsString(outbox.message(eventId)));
		old.remove("creditedAmount");
		old.remove("creditedCurrency");

		TransferEventMessage message = json.readValue(old.toString(), TransferEventMessage.class);
		assertThat(message.creditedAmount()).isNull();
		assertThat(message.creditedCurrency()).isNull();
		handle.handle(message);

		assertThat(outbox.messages(receiver))
			.containsExactly("Recibiste PYG 1.500.000 de ****" + last4(source) + ".");
		assertThat(outbox.messages(sender))
			.containsExactly("Enviaste PYG 1.500.000 a ****" + last4(destination) + ".");
	}

}

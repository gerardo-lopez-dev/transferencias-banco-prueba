package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.shared.events.TransferEventMessage;
import py.bancoprueba.banking.shared.events.TransferEventType;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.OutboxDb;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import tools.jackson.databind.json.JsonMapper;

/**
 * The outbox event is written in the SAME transaction as the money (D2): a completed transfer leaves exactly one
 * PENDING event; a rejection, a rollback or a replay leaves none (or no new one); a reversal leaves its own event.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class OutboxAppendTest {

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	@MockitoSpyBean
	private TransferAuditOutputPort audit;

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
		customer = db.customer();
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(db.customer(), "PYG", "100000");
	}

	private TransferCommand command(UUID key, String amount) {
		return new TransferCommand(customer, new IdempotencyKey(key), source.id(), destination.number(), amount, null);
	}

	private Transfer transfer(String amount) {
		return ((TransferResult.Completed) transferMoney.transfer(command(UUID.randomUUID(), amount))).transfer();
	}

	@Test
	void aCompletedTransferLeavesExactlyOnePendingEventWithMaskedNumbersOnly() {
		Transfer transfer = transfer("1500000");

		List<Map<String, Object>> events = outbox.eventsOfTransfer(transfer.id());
		assertThat(events).hasSize(1);
		Map<String, Object> row = events.getFirst();
		TransferEventMessage message = outbox.message(UUID.fromString(row.get("id").toString()));
		String payload = (String) row.get("payload");

		SoftAssertions.assertSoftly(softly -> {
			softly.assertThat(row.get("event_type")).isEqualTo("TRANSFER_COMPLETED");
			softly.assertThat(row.get("status")).isEqualTo("PENDING");
			softly.assertThat(row.get("attempts")).isEqualTo(0);
			softly.assertThat(row.get("last_error")).isNull();
			softly.assertThat(row.get("published_at")).isNull();

			softly.assertThat(message.eventId()).isEqualTo(UUID.fromString(row.get("id").toString()));
			softly.assertThat(message.type()).isEqualTo(TransferEventType.TRANSFER_COMPLETED);
			softly.assertThat(message.transferId()).isEqualTo(transfer.id());
			softly.assertThat(message.sourceAccountId()).isEqualTo(source.id());
			softly.assertThat(message.destinationAccountId()).isEqualTo(destination.id());
			softly.assertThat(message.sourceMaskedNumber()).isEqualTo("****" + last4(source));
			softly.assertThat(message.destinationMaskedNumber()).isEqualTo("****" + last4(destination));
			softly.assertThat(message.amount()).isEqualTo("1500000");
			softly.assertThat(message.currency()).isEqualTo("PYG");
			softly.assertThat(message.occurredAt()).isEqualTo(transfer.completedAt());

			softly.assertThat(payload).doesNotContain(source.number()).doesNotContain(destination.number());
		});
	}

	@Test
	void theAmountOfADollarTransferKeepsItsScaleAsText() {
		Account usdSource = db.account(customer, "USD", "500.00");
		Account usdDestination = db.account(db.customer(), "USD", "0");
		Transfer transfer = ((TransferResult.Completed) transferMoney.transfer(new TransferCommand(customer,
				new IdempotencyKey(UUID.randomUUID()), usdSource.id(), usdDestination.number(), "25.5", null))).transfer();

		UUID eventId = outbox.eventId(transfer.id(), "TRANSFER_COMPLETED");
		assertThat(outbox.message(eventId).amount()).isEqualTo("25.50");
		assertThat(outbox.message(eventId).currency()).isEqualTo("USD");
	}

	@Test
	void aFailureBeforeTheCommitLeavesNoEventAndNoMoneyMoved() {
		doThrow(new IllegalStateException("audit down")).when(audit).completed(any());

		assertThatThrownBy(() -> transferMoney.transfer(command(UUID.randomUUID(), "1500000")))
			.isInstanceOf(IllegalStateException.class);

		assertThat(outbox.eventsOfSourceAccount(source.id())).isEmpty();
		assertThat(db.transfers(customer)).isZero();
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
	}

	@Test
	void aRejectedTransferLeavesNoEvent() {
		TransferResult result = transferMoney.transfer(command(UUID.randomUUID(), "9000000"));

		assertThat(result).isInstanceOf(TransferResult.Rejected.class);
		assertThat(db.transfers(customer, "RECHAZADA")).isEqualTo(1);
		assertThat(outbox.eventsOfSourceAccount(source.id())).isEmpty();
	}

	@Test
	void anIdempotentReplayDoesNotAddAnotherEvent() {
		UUID key = UUID.randomUUID();
		Transfer first = ((TransferResult.Completed) transferMoney.transfer(command(key, "1000"))).transfer();
		Transfer replay = ((TransferResult.Completed) transferMoney.transfer(command(key, "1000"))).transfer();

		assertThat(replay.id()).isEqualTo(first.id());
		assertThat(outbox.eventsOfSourceAccount(source.id())).hasSize(1);
		assertThat(outbox.eventsOfTransfer(first.id())).hasSize(1);
	}

	@Test
	void aReversalLeavesItsOwnReversedEvent() {
		Transfer transfer = transfer("1500000");

		reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null));

		List<Map<String, Object>> events = outbox.eventsOfTransfer(transfer.id());
		assertThat(events).extracting(row -> row.get("event_type")).containsExactlyInAnyOrder("TRANSFER_COMPLETED",
				"TRANSFER_REVERSED");
		assertThat(events).extracting(row -> row.get("status")).containsOnly("PENDING");
		UUID reversedId = outbox.eventId(transfer.id(), "TRANSFER_REVERSED");
		TransferEventMessage message = outbox.message(reversedId);
		assertThat(message.type()).isEqualTo(TransferEventType.TRANSFER_REVERSED);
		assertThat(message.sourceMaskedNumber()).isEqualTo("****" + last4(source));
		assertThat(message.destinationMaskedNumber()).isEqualTo("****" + last4(destination));
		assertThat(message.amount()).isEqualTo("1500000");
		assertThat((String) outbox.event(reversedId).get("payload")).doesNotContain(source.number())
			.doesNotContain(destination.number());
	}

	@Test
	void aReversalThatRollsBackLeavesNoReversedEvent() {
		Transfer transfer = transfer("1500000");
		doThrow(new IllegalStateException("audit down")).when(audit).reversed(any());

		assertThatThrownBy(() -> reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null)))
			.isInstanceOf(IllegalStateException.class);

		assertThat(outbox.eventsOfTransfer(transfer.id())).extracting(row -> row.get("event_type"))
			.containsExactly("TRANSFER_COMPLETED");
	}

	private static String last4(Account account) {
		return account.number().substring(account.number().length() - 4);
	}

}

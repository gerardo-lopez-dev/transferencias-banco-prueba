package py.bancoprueba.banking.transfers.framework.adapters.output.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/** The audit events of transfers are written with the transfer's transaction: they commit and roll back with it. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TransferAuditAdapterTest {

	@Autowired
	private TransferAuditOutputPort audit;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private Transfer pending(UUID customer) {
		return Transfer.pending(UUID.randomUUID(), customer, UUID.randomUUID(), null, "4321",
				new Money(new BigDecimal("1000"), Currency.PYG), null, Instant.now());
	}

	private List<Map<String, Object>> events(Transfer transfer) {
		return jdbc.queryForList("SELECT * FROM audit.tbq_audit_log WHERE resource = ?", "transfer:" + transfer.id());
	}

	@Test
	void completedAndRejectedWriteTheirEventWithTheResource() {
		Transfer completed = pending(UUID.randomUUID()).complete(Instant.now());
		Transfer rejected = pending(UUID.randomUUID()).reject(RejectionReason.DAILY_LIMIT_EXCEEDED);
		TransactionTemplate tx = new TransactionTemplate(transactionManager);

		tx.executeWithoutResult(status -> {
			audit.completed(completed);
			audit.rejected(rejected);
		});

		Map<String, Object> completedEvent = events(completed).get(0);
		assertThat(completedEvent.get("action")).isEqualTo("TRANSFER_COMPLETED");
		assertThat(completedEvent.get("role")).isEqualTo("CLIENTE");
		assertThat(completedEvent.get("result")).isEqualTo("COMPLETADA");
		Map<String, Object> rejectedEvent = events(rejected).get(0);
		assertThat(rejectedEvent.get("action")).isEqualTo("TRANSFER_REJECTED");
		assertThat(rejectedEvent.get("result")).isEqualTo("DAILY_LIMIT_EXCEEDED");
	}

	@Test
	void aRollbackAlsoRemovesTheEvent() {
		Transfer completed = pending(UUID.randomUUID()).complete(Instant.now());
		TransactionTemplate tx = new TransactionTemplate(transactionManager);

		tx.executeWithoutResult(status -> {
			audit.completed(completed);
			assertThat(events(completed)).hasSize(1);
			status.setRollbackOnly();
		});

		assertThat(events(completed)).isEmpty();
	}

	@Test
	void aRepetitionWritesNoNewEvent() {
		CommittedAccounts db = new CommittedAccounts(jdbc);
		UUID customer = db.customer();
		Account source = db.account(customer, "PYG", "10000");
		Account destination = db.account(db.customer(), "PYG", "0");
		TransferCommand command = new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()), source.id(),
				destination.number(), "1000", null);

		TransferResult first = transferMoney.transfer(command);
		transferMoney.transfer(command);
		transferMoney.transfer(command);

		Transfer transfer = ((TransferResult.Completed) first).transfer();
		assertThat(events(transfer)).hasSize(1);
		assertThat(db.auditEvents("transfer:" + transfer.id())).isEqualTo(1);
	}

}

package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * "Everything in one transaction" for the reversal (D10): a failure after the money moved leaves nothing behind. Two
 * failures, at two different points: the very last step (the audit event, after the counter-entries, the daily usage and
 * the new state), and a database error in the middle of the posting (after the destination was debited).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TransferReversalAtomicityTest {

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	@MockitoSpyBean
	private TransferAuditOutputPort audit;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	private UUID customer;

	private Account source;

	private Account destination;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(db.customer(), "PYG", "100000");
	}

	@AfterEach
	void tearDown() {
		reset(audit);
	}

	private Transfer transfer(String amount) {
		return ((TransferResult.Completed) transferMoney.transfer(new TransferCommand(customer,
				new IdempotencyKey(UUID.randomUUID()), source.id(), destination.number(), amount, null))).transfer();
	}

	@Test
	void aFailureAfterTheCounterEntriesUndoesEverything() {
		Transfer transfer = transfer("1500000");
		List<Map<String, Object>> entriesBefore = db.entriesOfTransfer(transfer.id());
		Map<String, Object> rowBefore = db.transferRow(transfer.id());
		doThrow(new IllegalStateException("audit down")).when(audit).reversed(any());

		assertThatThrownBy(() -> reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null)))
			.isInstanceOf(IllegalStateException.class);

		assertThat(db.balance(source)).isEqualByComparingTo("3500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("1600000");
		assertThat(db.entriesOfTransfer(transfer.id())).isEqualTo(entriesBefore).hasSize(2);
		assertThat(db.transferRow(transfer.id())).isEqualTo(rowBefore);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");
		assertThat(db.auditActions("transfer:" + transfer.id())).containsExactly("TRANSFER_COMPLETED");
	}

	@Test
	void aDatabaseErrorWhileCreditingTheSourceUndoesTheAlreadyDebitedDestination() {
		Transfer transfer = transfer("1000");
		// The source holds the largest balance DECIMAL(19,4) accepts: giving back 1000 fails in the database, AFTER the
		// destination was debited (the posting writes the debited account first).
		jdbc.update("UPDATE accounts.tbq_accounts SET balance = 999999999999999 WHERE id = ?", source.id().toString());
		List<Map<String, Object>> entriesBefore = db.entriesOfTransfer(transfer.id());

		assertThatThrownBy(() -> reverseTransfer.reverse(new ReverseTransferCommand(transfer.id(), "operador1", null)))
			.isInstanceOf(RuntimeException.class);

		assertThat(db.balance(source)).isEqualByComparingTo("999999999999999");
		assertThat(db.balance(destination)).isEqualByComparingTo("101000");
		assertThat(db.entriesOfTransfer(transfer.id())).isEqualTo(entriesBefore);
		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1000");
	}

}

package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import io.micrometer.core.instrument.MeterRegistry;
import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * RA4: the business counters move with real transfers against SQL Server. Counters are shared by the whole
 * context, so every check compares with the value before the action.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TransferMetricsTest {

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverse;

	@Autowired
	private MeterRegistry registry;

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
		source = db.account(customer, "PYG", "1000000");
		destination = db.account(db.customer(), "PYG", "0");
	}

	private TransferCommand command(UUID key, String amount) {
		return new TransferCommand(customer, new IdempotencyKey(key), source.id(), destination.number(), amount, "Alquiler");
	}

	private double count(String status, String reason) {
		var counter = registry.find("banking.transfers").tags("status", status, "reason", reason).counter();
		return counter == null ? 0 : counter.count();
	}

	private long durations() {
		var timer = registry.find("banking.transfers.duration").timer();
		return timer == null ? 0 : timer.count();
	}

	@Test
	void aCompletedTransferCountsOnceAndItsReplayDoesNot() {
		double before = count("COMPLETADA", "none");
		long timed = durations();
		TransferCommand command = command(UUID.randomUUID(), "1000");

		transferMoney.transfer(command);
		transferMoney.transfer(command);

		assertThat(count("COMPLETADA", "none")).isEqualTo(before + 1);
		assertThat(durations()).isEqualTo(timed + 2);
	}

	@Test
	void anInsufficientFundsRejectionCountsWithItsReasonAndItsReplayDoesNot() {
		double before = count("RECHAZADA", "INSUFFICIENT_FUNDS");
		TransferCommand command = command(UUID.randomUUID(), "1000001");

		TransferResult first = transferMoney.transfer(command);
		transferMoney.transfer(command);

		assertThat(first).isInstanceOf(TransferResult.Rejected.class);
		assertThat(count("RECHAZADA", "INSUFFICIENT_FUNDS")).isEqualTo(before + 1);
	}

	@Test
	void aReversalCountsAfterItCommits() {
		TransferResult.Completed completed = (TransferResult.Completed) transferMoney
			.transfer(command(UUID.randomUUID(), "1000"));
		double before = count("REVERSADA", "none");

		reverse.reverse(new ReverseTransferCommand(completed.transfer().id(), "operador1", "Error del cliente"));

		assertThat(count("REVERSADA", "none")).isEqualTo(before + 1);
	}

	@Test
	void aRefusedReversalDoesNotCount() {
		TransferResult.Completed completed = (TransferResult.Completed) transferMoney
			.transfer(command(UUID.randomUUID(), "1000"));
		reverse.reverse(new ReverseTransferCommand(completed.transfer().id(), "operador1", "Error del cliente"));
		double before = count("REVERSADA", "none");

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> reverse
			.reverse(new ReverseTransferCommand(completed.transfer().id(), "operador1", "Otra vez")))
			.isInstanceOf(py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException.class);

		assertThat(count("REVERSADA", "none")).isEqualTo(before);
	}

}

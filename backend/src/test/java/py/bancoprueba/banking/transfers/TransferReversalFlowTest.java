package py.bancoprueba.banking.transfers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.TestTokens;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * The reversal test of the statement (D10), with committed data and through the real filter chain: transfer, reverse,
 * and check that the money, the ledger, the daily usage and the audit all tell the same story.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TransferReversalFlowTest {

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private JdbcTemplate jdbc;

	private CommittedAccounts db;

	private UUID customer;

	private Account source;

	private Account destination;

	private String operator;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(db.customer(), "PYG", "100000");
		operator = TestTokens.operator(encoder);
	}

	private Transfer transfer(String amount) {
		TransferResult result = transferMoney.transfer(new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()),
				source.id(), destination.number(), amount, null));
		return ((TransferResult.Completed) result).transfer();
	}

	private ResultActions reverse(UUID transferId, String body) throws Exception {
		var request = post("/api/v1/operations/transfers/" + transferId + "/reversal").header(HttpHeaders.AUTHORIZATION,
				operator);
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mvc.perform(request);
	}

	// ---- the PDF test: "prueba de reversa"

	@Test
	void reversalRestoresTheBalancesWithCounterEntriesAndLeavesTheOriginalsUntouched() throws Exception {
		Transfer transfer = transfer("1500000");
		List<Map<String, Object>> originals = db.entriesOfTransfer(transfer.id());
		assertThat(originals).hasSize(2);
		assertThat(db.balance(source)).isEqualByComparingTo("3500000");
		assertThat(db.balance(destination)).isEqualByComparingTo("1600000");
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");

		reverse(transfer.id(), "{\"reason\":\"Error del cliente\"}")
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.id").value(transfer.id().toString()))
			.andExpect(jsonPath("$.status").value("REVERSADA"))
			.andExpect(jsonPath("$.reversedBy").value("operador-test"))
			.andExpect(jsonPath("$.reversedAt").isNotEmpty())
			.andExpect(jsonPath("$.completedAt").isNotEmpty())
			.andExpect(jsonPath("$.amount").value("1500000"));

		// reads of the final state; the preconditions stay hard so the soft block below never trips over them
		List<Map<String, Object>> all = db.entriesOfTransfer(transfer.id());
		assertThat(all).hasSize(4);
		List<Map<String, Object>> counterEntries = all.stream().filter(row -> !originals.contains(row)).toList();
		assertThat(counterEntries).hasSize(2);
		Map<String, Object> debit = counterEntries.stream().filter(r -> "DEBIT".equals(r.get("type"))).findFirst().orElseThrow();
		Map<String, Object> credit = counterEntries.stream().filter(r -> "CREDIT".equals(r.get("type"))).findFirst().orElseThrow();
		Map<String, Object> row = db.transferRow(transfer.id());
		Map<String, Object> event = jdbc.queryForMap(
				"SELECT actor, role, result FROM audit.tbq_audit_log WHERE resource = ? AND action = 'TRANSFER_REVERSED'",
				"transfer:" + transfer.id());

		SoftAssertions.assertSoftly(softly -> {
			// 1. the balances are exactly the ones before the transfer
			softly.assertThat(db.balance(source)).isEqualByComparingTo("5000000");
			softly.assertThat(db.balance(destination)).isEqualByComparingTo("100000");

			// 2. four entries with the same transfer_id: the two originals did not change, two new counter-entries appeared
			softly.assertThat(all).containsAll(originals);
			softly.assertThat(debit.get("account_id").toString()).isEqualToIgnoringCase(destination.id().toString());
			softly.assertThat(credit.get("account_id").toString()).isEqualToIgnoringCase(source.id().toString());
			softly.assertThat((BigDecimal) debit.get("amount")).isEqualByComparingTo("1500000");
			softly.assertThat((BigDecimal) credit.get("amount")).isEqualByComparingTo("1500000");
			softly.assertThat((String) debit.get("description")).startsWith("Reversa: Transferencia de ****");
			softly.assertThat((String) credit.get("description")).startsWith("Reversa: Transferencia a ****");

			// 3. balance_after chains: each account goes 1 original step, then back to where it started
			softly.assertThat((BigDecimal) debit.get("balance_after")).isEqualByComparingTo("100000");
			softly.assertThat((BigDecimal) credit.get("balance_after")).isEqualByComparingTo("5000000");
			softly.assertThat(db.entries(source)).isEqualTo(2);
			softly.assertThat(db.entries(destination)).isEqualTo(2);

			// 4. the transfer is REVERSADA, with when and by whom, and it keeps its completion date
			softly.assertThat(row.get("status")).isEqualTo("REVERSADA");
			softly.assertThat(row.get("reversed_at")).isNotNull();
			softly.assertThat(row.get("reversed_by")).isEqualTo("operador-test");
			softly.assertThat(row.get("reversal_reason")).isEqualTo("Error del cliente");
			softly.assertThat(row.get("completed_at")).isNotNull();

			// 5. the daily limit came back, and it still matches the sum of the COMPLETADA transfers
			softly.assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
			softly.assertThat(db.completedTotal(customer, "PYG")).isEqualByComparingTo("0");

			// 6. the audit trail: the completion and the reversal, by the operator
			softly.assertThat(db.auditActions("transfer:" + transfer.id())).containsExactly("TRANSFER_COMPLETED", "TRANSFER_REVERSED");
			softly.assertThat(event.get("actor")).isEqualTo("operador-test");
			softly.assertThat(event.get("role")).isEqualTo("OPERADOR");
			softly.assertThat(event.get("result")).isEqualTo("REVERSADA");
			softly.assertThat(event.toString()).doesNotContain("Error del cliente");
		});
	}

	@Test
	void theReasonIsOptional() throws Exception {
		Transfer withoutBody = transfer("1000");
		Transfer withEmptyObject = transfer("2000");

		reverse(withoutBody.id(), null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSADA"));
		reverse(withEmptyObject.id(), "{}").andExpect(status().isOk());

		assertThat(db.transferRow(withoutBody.id()).get("reversal_reason")).isNull();
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
	}

	// ---- twice

	@Test
	void reversingTwiceIsAConflictAndTheMoneyReturnsOnlyOnce() throws Exception {
		Transfer transfer = transfer("1500000");
		reverse(transfer.id(), null).andExpect(status().isOk());

		reverse(transfer.id(), "{}").andExpect(status().isConflict())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("TRANSFER_ALREADY_REVERSED"))
			.andExpect(jsonPath("$.detail").value("La transferencia ya estaba reversada."));

		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("100000");
		assertThat(db.entriesOfTransfer(transfer.id())).hasSize(4);
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("0");
		assertThat(db.auditActions("transfer:" + transfer.id()))
			.containsExactly("TRANSFER_COMPLETED", "TRANSFER_REVERSED", "REVERSAL_REJECTED");
	}

	// ---- the destination already spent the money

	@Test
	void aDestinationWithoutTheMoneyRefusesTheReversalAndNothingChanges() throws Exception {
		Transfer transfer = transfer("1500000");
		// The destination spends the money it received: 1600000 - 1550000 = 50000 left, less than the 1500000 to return.
		jdbc.update("UPDATE accounts.tbq_accounts SET balance = 50000 WHERE id = ?", destination.id().toString());
		List<Map<String, Object>> entriesBefore = db.entriesOfTransfer(transfer.id());

		reverse(transfer.id(), "{}").andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("REVERSAL_INSUFFICIENT_FUNDS"))
			.andExpect(jsonPath("$.detail").value("La cuenta de destino no tiene saldo para devolver el dinero."));

		assertThat(db.balance(destination)).isEqualByComparingTo("50000");
		assertThat(db.balance(source)).isEqualByComparingTo("3500000");
		assertThat(db.entriesOfTransfer(transfer.id())).isEqualTo(entriesBefore);
		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
		assertThat(db.transferRow(transfer.id()).get("reversed_at")).isNull();
		assertThat(db.dailyUsage(customer, "PYG")).isEqualByComparingTo("1500000");
		assertThat(db.auditActions("transfer:" + transfer.id())).containsExactly("TRANSFER_COMPLETED", "REVERSAL_REJECTED");
		assertThat(jdbc.queryForObject(
				"SELECT result FROM audit.tbq_audit_log WHERE resource = ? AND action = 'REVERSAL_REJECTED'", String.class,
				"transfer:" + transfer.id())).isEqualTo("REVERSAL_INSUFFICIENT_FUNDS");
	}

	@Test
	void anInactiveDestinationDoesNotStopTheReversal() throws Exception {
		Transfer transfer = transfer("1500000");
		jdbc.update("UPDATE accounts.tbq_accounts SET status = 'INACTIVE' WHERE id IN (?, ?)", source.id().toString(),
				destination.id().toString());

		reverse(transfer.id(), null).andExpect(status().isOk());

		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.balance(destination)).isEqualByComparingTo("100000");
	}

}

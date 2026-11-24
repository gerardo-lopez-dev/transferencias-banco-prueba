package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static py.bancoprueba.banking.support.ContractAssertions.conformsToContract;

import java.util.UUID;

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

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.support.CommittedAccounts;
import py.bancoprueba.banking.support.CommittedAccounts.Account;
import py.bancoprueba.banking.support.TestTokens;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;

/**
 * /api/v1/operations through the real filter chain, with committed data, against the OpenAPI contract: the operator's
 * list, the reversal and its error answers, and the roles (the customer gets 403 here, the operator gets 403 on the
 * customer's endpoints). The money story of the reversal is in {@code TransferReversalFlowTest}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class OperationsControllerTest {

	private static final String OPERATIONS = "/api/v1/operations/transfers";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtEncoder encoder;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TransferMoneyUseCase transferMoney;

	@Autowired
	private ReverseTransferUseCase reverseTransfer;

	private CommittedAccounts db;

	private UUID customer;

	private String username;

	private Account source;

	private Account destination;

	private String operator;

	private String customerToken;

	@BeforeEach
	void setUp() {
		db = new CommittedAccounts(jdbc);
		customer = db.customer();
		username = db.user(customer);
		source = db.account(customer, "PYG", "5000000");
		destination = db.account(db.customer(), "PYG", "0");
		operator = TestTokens.operator(encoder);
		customerToken = TestTokens.customer(encoder, customer, username);
	}

	private Transfer transfer(String amount) {
		TransferResult result = transferMoney.transfer(new TransferCommand(customer, new IdempotencyKey(UUID.randomUUID()),
				source.id(), destination.number(), amount, null));
		return switch (result) {
			case TransferResult.Completed completed -> completed.transfer();
			case TransferResult.Rejected rejected -> rejected.transfer();
			case TransferResult.KeyReused reused -> throw new AssertionError();
		};
	}

	// ---- the operator's list

	@Test
	void theListShowsTheNewestTransfersWithTheUsernameAndWhetherTheyAreReversible() throws Exception {
		Transfer reversed = transfer("1000");
		reverseTransfer.reverse(new ReverseTransferCommand(reversed.id(), "operador1", null));
		Transfer rejected = transfer("999999999");
		Transfer reversible = transfer("2000");

		String body = mvc.perform(get(OPERATIONS + "?size=3").header(HttpHeaders.AUTHORIZATION, operator))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.size").value(3))
			.andExpect(jsonPath("$.items.length()").value(3))
			.andExpect(jsonPath("$.items[0].id").value(reversible.id().toString()))
			.andExpect(jsonPath("$.items[0].status").value("COMPLETADA"))
			.andExpect(jsonPath("$.items[0].reversible").value(true))
			.andExpect(jsonPath("$.items[0].customerUsername").value(username))
			.andExpect(jsonPath("$.items[0].sourceMaskedNumber").value("****" + source.number().substring(6)))
			.andExpect(jsonPath("$.items[1].id").value(rejected.id().toString()))
			.andExpect(jsonPath("$.items[1].status").value("RECHAZADA"))
			.andExpect(jsonPath("$.items[1].rejectionReason").isNotEmpty())
			.andExpect(jsonPath("$.items[1].reversible").value(false))
			.andExpect(jsonPath("$.items[2].id").value(reversed.id().toString()))
			.andExpect(jsonPath("$.items[2].status").value("REVERSADA"))
			.andExpect(jsonPath("$.items[2].reversedBy").value("operador1"))
			.andExpect(jsonPath("$.items[2].reversible").value(false))
			.andReturn().getResponse().getContentAsString();

		// the operator sees the username, never the full numbers, the name or the document of the customer
		assertThat(body).doesNotContain(source.number()).doesNotContain(destination.number()).doesNotContain("Test customer");
	}

	@Test
	void aConvertedTransferShowsWhatWasCreditedAndTheRateAndItsReversalReturnsIt() throws Exception {
		Account usd = db.account(db.customer(), "USD", "0.00");
		TransferResult result = transferMoney.transfer(new TransferCommand(customer,
				new IdempotencyKey(UUID.randomUUID()), source.id(), usd.number(), "1500000", null));
		Transfer converted = ((TransferResult.Completed) result).transfer();

		mvc.perform(get(OPERATIONS + "?size=1").header(HttpHeaders.AUTHORIZATION, operator))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.items[0].id").value(converted.id().toString()))
			.andExpect(jsonPath("$.items[0].creditedAmount").value("202.70"))
			.andExpect(jsonPath("$.items[0].creditedCurrency").value("USD"))
			.andExpect(jsonPath("$.items[0].exchangeRate").value("7400"))
			.andExpect(jsonPath("$.items[0].rateSide").value("SELL"));

		mvc.perform(post(OPERATIONS + "/" + converted.id() + "/reversal").header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.status").value("REVERSADA"))
			.andExpect(jsonPath("$.creditedAmount").value("202.70"))
			.andExpect(jsonPath("$.rateSide").value("SELL"));
		assertThat(db.balance(source)).isEqualByComparingTo("5000000");
		assertThat(db.balance(usd)).isEqualByComparingTo("0.00");
	}

	@Test
	void aCustomerWithoutUserHasANullUsernameInsteadOfBreakingTheList() throws Exception {
		UUID noUser = db.customer();
		Account theirSource = db.account(noUser, "PYG", "1000");
		transferMoney.transfer(new TransferCommand(noUser, new IdempotencyKey(UUID.randomUUID()), theirSource.id(),
				destination.number(), "10", null));

		mvc.perform(get(OPERATIONS + "?size=1").header(HttpHeaders.AUTHORIZATION, operator))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.items[0].customerUsername").isEmpty())
			.andExpect(jsonPath("$.items[0].reversible").value(true));
	}

	@Test
	void anInvalidPageIsA400() throws Exception {
		mvc.perform(get(OPERATIONS + "?size=0").header(HttpHeaders.AUTHORIZATION, operator))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
	}

	// ---- the reversal: the error answers

	@Test
	void anUnknownTransferIs404() throws Exception {
		mvc.perform(post(OPERATIONS + "/" + UUID.randomUUID() + "/reversal").header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isNotFound())
			.andExpect(conformsToContract())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("TRANSFER_NOT_FOUND"))
			.andExpect(jsonPath("$.detail").value("No encontramos la transferencia."));
	}

	@Test
	void aRejectedTransferIsNotReversible() throws Exception {
		Transfer rejected = transfer("999999999");

		mvc.perform(post(OPERATIONS + "/" + rejected.id() + "/reversal").header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("TRANSFER_NOT_REVERSIBLE"))
			.andExpect(jsonPath("$.detail").value("Solo se pueden reversar transferencias completadas."));

		assertThat(db.transferRow(rejected.id()).get("status")).isEqualTo("RECHAZADA");
		assertThat(db.auditActions("transfer:" + rejected.id())).containsExactly("TRANSFER_REJECTED", "REVERSAL_REJECTED");
		assertThat(jdbc.queryForObject(
				"SELECT result FROM audit.tbq_audit_log WHERE resource = ? AND action = 'REVERSAL_REJECTED'", String.class,
				"transfer:" + rejected.id())).isEqualTo("TRANSFER_NOT_REVERSIBLE");
	}

	@Test
	void aReasonOverThe140CharactersIsA400AndNothingChanges() throws Exception {
		Transfer transfer = transfer("1000");

		mvc.perform(post(OPERATIONS + "/" + transfer.id() + "/reversal").header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"" + "x".repeat(141) + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
	}

	@Test
	void aMalformedBodyOrIdIsA400() throws Exception {
		Transfer transfer = transfer("1000");

		mvc.perform(post(OPERATIONS + "/" + transfer.id() + "/reversal").header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{not json"))
			.andExpect(status().isBadRequest());
		mvc.perform(post(OPERATIONS + "/not-a-uuid/reversal").header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isBadRequest());
		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
	}

	@Test
	void theReasonIsStoredWithTheTransferButNeverAuditedOrReturned() throws Exception {
		Transfer transfer = transfer("1000");

		String body = mvc.perform(post(OPERATIONS + "/" + transfer.id() + "/reversal")
			.header(HttpHeaders.AUTHORIZATION, operator)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"Pedido de Juan Pérez\"}"))
			.andExpect(status().isOk())
			.andExpect(conformsToContract())
			.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("Juan");
		assertThat(db.transferRow(transfer.id()).get("reversal_reason")).isEqualTo("Pedido de Juan Pérez");
		assertThat(jdbc.queryForList("SELECT CONCAT(actor, role, resource, result, ip) FROM audit.tbq_audit_log WHERE resource = ?",
				String.class, "transfer:" + transfer.id())).noneMatch(row -> row != null && row.contains("Juan"));
	}

	// ---- roles

	@Test
	void aCustomerGets403OnEveryOperation() throws Exception {
		Transfer transfer = transfer("1000");

		mvc.perform(get(OPERATIONS).header(HttpHeaders.AUTHORIZATION, customerToken))
			.andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mvc.perform(post(OPERATIONS + "/" + transfer.id() + "/reversal").header(HttpHeaders.AUTHORIZATION, customerToken)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}"))
			.andExpect(status().isForbidden())
			.andExpect(conformsToContract())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		assertThat(db.transferRow(transfer.id()).get("status")).isEqualTo("COMPLETADA");
		assertThat(db.balance(source)).isEqualByComparingTo("4999000");
	}

	@Test
	void withoutATokenItIsA401() throws Exception {
		mvc.perform(get(OPERATIONS)).andExpect(status().isUnauthorized());
		mvc.perform(post(OPERATIONS + "/" + UUID.randomUUID() + "/reversal").contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isUnauthorized());
	}

}

package py.bancoprueba.banking.transfers.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.application.usecases.FindMaskedAccountNumbersUseCase;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.authentication.application.usecases.FindUsernamesByCustomerIdsUseCase;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.application.ports.output.TransferQueryOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.OperatorTransfer;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException;
import py.bancoprueba.banking.transfers.domain.vo.Paged;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;

/** The three queries of D6 against fake ports: ownership, the audit of a foreign access and the `reversible` flag. */
class TransferQueriesTest {

	private static final Duration WINDOW = Duration.ofHours(24);

	private static final Instant NOW = Instant.parse("2026-11-18T15:00:00Z");

	private static final UUID CUSTOMER = UUID.randomUUID();

	private static final UUID OTHER = UUID.randomUUID();

	private static final UUID SOURCE_ID = UUID.randomUUID();

	private final TransferOutputPort transfers = mock(TransferOutputPort.class);

	private final TransferQueryOutputPort queries = mock(TransferQueryOutputPort.class);

	private final TransferAuditOutputPort audit = mock(TransferAuditOutputPort.class);

	private final FindMaskedAccountNumbersUseCase maskedNumbers = mock(FindMaskedAccountNumbersUseCase.class);

	private final FindUsernamesByCustomerIdsUseCase usernames = mock(FindUsernamesByCustomerIdsUseCase.class);

	private TransferDetailsReader reader;

	@BeforeEach
	void setUp() {
		reader = new TransferDetailsReader(maskedNumbers);
		when(maskedNumbers.find(any())).thenReturn(Map.of(SOURCE_ID, "****1234"));
	}

	private static Transfer completed(UUID customer, Instant completedAt) {
		return Transfer.pending(UUID.randomUUID(), customer, SOURCE_ID, UUID.randomUUID(), "4321",
				new Money(new BigDecimal("1500000"), Currency.PYG), null, completedAt.minusSeconds(1))
			.complete(completedAt);
	}

	// ---- the customer's list

	@Test
	void theCustomerListAddsTheMaskedSourceAndKeepsThePage() {
		Transfer transfer = completed(CUSTOMER, NOW);
		PageRequest request = new PageRequest(1, 5);
		when(queries.findByCustomer(CUSTOMER, request)).thenReturn(new Paged<>(List.of(transfer), 1, 5, 6));

		Paged<TransferDetails> page = new ListCustomerTransfersInputPort(queries, reader).list(CUSTOMER, request);

		assertThat(page.items()).containsExactly(new TransferDetails(transfer, "****1234"));
		assertThat(page.page()).isEqualTo(1);
		assertThat(page.size()).isEqualTo(5);
		assertThat(page.totalItems()).isEqualTo(6);
		assertThat(page.totalPages()).isEqualTo(2);
	}

	// ---- the detail

	@Test
	void theCustomerSeesTheirOwnTransfer() {
		Transfer transfer = completed(CUSTOMER, NOW);
		when(transfers.findById(transfer.id())).thenReturn(Optional.of(transfer));

		TransferDetails details = new GetCustomerTransferInputPort(transfers, audit, reader).get(CUSTOMER, transfer.id());

		assertThat(details).isEqualTo(new TransferDetails(transfer, "****1234"));
		verifyNoInteractions(audit);
	}

	@Test
	void aForeignTransferIsNotFoundAndTheAttemptIsAudited() {
		Transfer foreign = completed(OTHER, NOW);
		when(transfers.findById(foreign.id())).thenReturn(Optional.of(foreign));

		assertThatThrownBy(() -> new GetCustomerTransferInputPort(transfers, audit, reader).get(CUSTOMER, foreign.id()))
			.isInstanceOf(TransferNotFoundException.class);

		verify(audit).foreignAccess(foreign.id());
	}

	@Test
	void aMissingTransferIsTheSameExceptionWithoutAudit() {
		UUID missing = UUID.randomUUID();
		when(transfers.findById(missing)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> new GetCustomerTransferInputPort(transfers, audit, reader).get(CUSTOMER, missing))
			.isInstanceOf(TransferNotFoundException.class);

		verify(audit, never()).foreignAccess(any());
	}

	// ---- the operator's list

	@Test
	void theOperatorListMarksOnlyTheCompletedOnesInsideTheWindowAsReversible() {
		Transfer inside = completed(CUSTOMER, NOW.minus(Duration.ofHours(23)));
		Transfer atTheEdge = completed(CUSTOMER, NOW.minus(WINDOW));
		Transfer justOutside = completed(CUSTOMER, NOW.minus(WINDOW).minusMillis(1));
		Transfer reversed = completed(OTHER, NOW.minusSeconds(5)).reverse(NOW, "operador1", null, WINDOW);
		Transfer rejected = Transfer.pending(UUID.randomUUID(), OTHER, SOURCE_ID, null, "9999",
				new Money(new BigDecimal("10"), Currency.PYG), null, NOW.minusSeconds(60))
			.reject(RejectionReason.DESTINATION_NOT_FOUND);
		PageRequest request = new PageRequest(0, 20);
		Instant since = NOW.minus(WINDOW);
		when(queries.findRecent(since, request))
			.thenReturn(new Paged<>(List.of(inside, atTheEdge, justOutside, reversed, rejected), 0, 20, 5));
		when(usernames.find(any())).thenReturn(Map.of(CUSTOMER, "cliente1", OTHER, "cliente2"));
		ListRecentTransfersInputPort list = new ListRecentTransfersInputPort(queries, reader, usernames,
				new ReversalWindow(WINDOW), Clock.fixed(NOW, ZoneOffset.UTC));

		List<OperatorTransfer> items = list.list(request).items();

		assertThat(items).extracting(OperatorTransfer::reversible).containsExactly(true, true, false, false, false);
		assertThat(items).extracting(OperatorTransfer::customerUsername)
			.containsExactly("cliente1", "cliente1", "cliente1", "cliente2", "cliente2");
		assertThat(items.get(0).details().sourceMaskedNumber()).isEqualTo("****1234");
	}

	@Test
	void aCustomerWithoutUserHasNoUsernameInsteadOfAFailure() {
		Transfer transfer = completed(CUSTOMER, NOW);
		PageRequest request = new PageRequest(0, 20);
		when(queries.findRecent(any(), any())).thenReturn(new Paged<>(List.of(transfer), 0, 20, 1));
		when(usernames.find(any())).thenReturn(Map.of());
		ListRecentTransfersInputPort list = new ListRecentTransfersInputPort(queries, reader, usernames,
				new ReversalWindow(WINDOW), Clock.fixed(NOW, ZoneOffset.UTC));

		assertThat(list.list(request).items().getFirst().customerUsername()).isNull();
	}

	@Test
	void anEmptyPageNeverAsksForAccountsOrUsers() {
		when(queries.findRecent(any(), any())).thenReturn(new Paged<>(List.of(), 0, 20, 0));
		when(usernames.find(any())).thenReturn(Map.of());
		when(maskedNumbers.find(any())).thenReturn(Map.of());
		ListRecentTransfersInputPort list = new ListRecentTransfersInputPort(queries, reader, usernames,
				new ReversalWindow(WINDOW), Clock.fixed(NOW, ZoneOffset.UTC));

		Paged<OperatorTransfer> page = list.list(new PageRequest(0, 20));

		assertThat(page.items()).isEmpty();
		assertThat(page.totalPages()).isZero();
	}

}

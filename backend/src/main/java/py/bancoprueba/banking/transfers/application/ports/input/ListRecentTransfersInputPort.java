package py.bancoprueba.banking.transfers.application.ports.input;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.authentication.application.usecases.FindUsernamesByCustomerIdsUseCase;
import py.bancoprueba.banking.transfers.application.ports.output.TransferQueryOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.ListRecentTransfersUseCase;
import py.bancoprueba.banking.transfers.application.usecases.OperatorTransfer;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.vo.Paged;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;

/**
 * Use case: what the operator sees, the transfers of all customers inside the reversal window (D6). A transfer is
 * {@code reversible} exactly when {@code Transfer.reverse} would accept it now.
 */
@Service
@Transactional(readOnly = true)
public class ListRecentTransfersInputPort implements ListRecentTransfersUseCase {

	private final TransferQueryOutputPort queries;

	private final TransferDetailsReader details;

	private final FindUsernamesByCustomerIdsUseCase usernames;

	private final ReversalWindow window;

	private final Clock clock;

	ListRecentTransfersInputPort(TransferQueryOutputPort queries, TransferDetailsReader details,
			FindUsernamesByCustomerIdsUseCase usernames, ReversalWindow window, Clock clock) {
		this.queries = queries;
		this.details = details;
		this.usernames = usernames;
		this.window = window;
		this.clock = clock;
	}

	@Override
	public Paged<OperatorTransfer> list(PageRequest pageRequest) {
		Instant now = clock.instant();
		Paged<TransferDetails> page = details.details(queries.findRecent(now.minus(window.value()), pageRequest));
		Set<UUID> customerIds = page.items()
			.stream()
			.map(item -> item.transfer().customerId())
			.collect(Collectors.toSet());
		Map<UUID, String> names = usernames.find(customerIds);
		return page.map(item -> new OperatorTransfer(item, names.get(item.transfer().customerId()),
				item.transfer().isReversibleAt(now, window.value())));
	}

}

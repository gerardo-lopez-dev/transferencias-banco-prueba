package py.bancoprueba.banking.transfers.application.ports.input;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.transfers.application.ports.output.TransferQueryOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.ListCustomerTransfersUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** Use case: the customer's own transfers. The customer comes from the token, so no one else's can be listed. */
@Service
@Transactional(readOnly = true)
public class ListCustomerTransfersInputPort implements ListCustomerTransfersUseCase {

	private final TransferQueryOutputPort queries;

	private final TransferDetailsReader details;

	ListCustomerTransfersInputPort(TransferQueryOutputPort queries, TransferDetailsReader details) {
		this.queries = queries;
		this.details = details;
	}

	@Override
	public Paged<TransferDetails> list(UUID customerId, PageRequest pageRequest) {
		return details.details(queries.findByCustomer(customerId, pageRequest));
	}

}

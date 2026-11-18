package py.bancoprueba.banking.transfers.application.usecases;

import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** Use case: the transfers of a customer, and only theirs, newest first. */
public interface ListCustomerTransfersUseCase {

	Paged<TransferDetails> list(UUID customerId, PageRequest pageRequest);

}

package py.bancoprueba.banking.transfers.application.usecases;

import java.util.UUID;

/** Use case: one transfer of a customer. */
public interface GetCustomerTransferUseCase {

	/**
	 * @throws py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException if it does not exist, or it
	 *         is another customer's (the same exception for both; the foreign one is audited)
	 */
	TransferDetails get(UUID customerId, UUID transferId);

}

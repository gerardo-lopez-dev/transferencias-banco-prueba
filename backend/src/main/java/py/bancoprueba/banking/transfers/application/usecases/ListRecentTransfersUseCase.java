package py.bancoprueba.banking.transfers.application.usecases;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** Use case: the transfers of every customer in the last 24 hours, for the operator. */
public interface ListRecentTransfersUseCase {

	Paged<OperatorTransfer> list(PageRequest pageRequest);

}

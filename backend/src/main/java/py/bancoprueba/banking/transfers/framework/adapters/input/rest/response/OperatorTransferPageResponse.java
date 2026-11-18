package py.bancoprueba.banking.transfers.framework.adapters.input.rest.response;

import java.util.List;

import py.bancoprueba.banking.transfers.application.usecases.OperatorTransfer;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** One page of the recent transfers of all customers, for the operator. */
public record OperatorTransferPageResponse(List<OperatorTransferResponse> items, int page, int size, long totalItems,
		int totalPages) {

	public static OperatorTransferPageResponse from(Paged<OperatorTransfer> page) {
		return new OperatorTransferPageResponse(page.items().stream().map(OperatorTransferResponse::from).toList(),
				page.page(), page.size(), page.totalItems(), page.totalPages());
	}

}

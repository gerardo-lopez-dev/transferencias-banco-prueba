package py.bancoprueba.banking.transfers.framework.adapters.input.rest.response;

import java.util.List;

import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** One page of the customer's transfers, with the totals the client needs to draw the pager. */
public record TransferPageResponse(List<TransferResponse> items, int page, int size, long totalItems, int totalPages) {

	public static TransferPageResponse from(Paged<TransferDetails> page) {
		return new TransferPageResponse(page.items().stream().map(TransferResponse::from).toList(), page.page(),
				page.size(), page.totalItems(), page.totalPages());
	}

}

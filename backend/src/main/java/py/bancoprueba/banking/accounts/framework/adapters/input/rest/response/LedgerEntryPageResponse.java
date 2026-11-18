package py.bancoprueba.banking.accounts.framework.adapters.input.rest.response;

import java.util.List;

import py.bancoprueba.banking.accounts.domain.vo.EntryPage;

/** One page of entries, with the totals the client needs to draw the pager. */
public record LedgerEntryPageResponse(List<LedgerEntryResponse> items, int page, int size, long totalItems,
		int totalPages) {

	public static LedgerEntryPageResponse from(EntryPage page) {
		return new LedgerEntryPageResponse(page.items().stream().map(LedgerEntryResponse::from).toList(),
				page.page(), page.size(), page.totalItems(), page.totalPages());
	}

}

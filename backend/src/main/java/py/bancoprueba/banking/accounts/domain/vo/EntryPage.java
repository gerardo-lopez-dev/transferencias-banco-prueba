package py.bancoprueba.banking.accounts.domain.vo;

import java.util.List;
import java.util.Objects;

import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;

/** One page of ledger entries, plus how many exist in total. */
public record EntryPage(List<LedgerEntry> items, int page, int size, long totalItems) {

	public EntryPage {
		items = List.copyOf(Objects.requireNonNull(items, "items"));
	}

	public int totalPages() {
		return (int) ((totalItems + size - 1) / size);
	}

}

package py.bancoprueba.banking.accounts.framework.adapters.input.rest.response;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;

/**
 * Ledger entry as the API shows it: amounts as plain text with the scale of the currency, the counterpart
 * account masked (or {@code null}), and the date as a UTC instant.
 */
public record LedgerEntryResponse(UUID id, Instant occurredAt, String type, String amount, String balanceAfter,
		String description, String counterpartyMaskedNumber) {

	public static LedgerEntryResponse from(LedgerEntry entry) {
		return new LedgerEntryResponse(entry.id(), entry.occurredAt(), entry.type().name(),
				entry.amount().amount().toPlainString(), entry.balanceAfter().amount().toPlainString(),
				entry.description(),
				entry.counterpartyNumber() == null ? null : entry.counterpartyNumber().masked());
	}

}

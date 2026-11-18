package py.bancoprueba.banking.transfers.application.ports.input;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import py.bancoprueba.banking.accounts.application.usecases.FindMaskedAccountNumbersUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferDetails;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** Adds the masked number of the source to transfers, asking {@code accounts} once for the whole page. */
@Component
class TransferDetailsReader {

	private final FindMaskedAccountNumbersUseCase maskedNumbers;

	TransferDetailsReader(FindMaskedAccountNumbersUseCase maskedNumbers) {
		this.maskedNumbers = maskedNumbers;
	}

	TransferDetails details(Transfer transfer) {
		return details(List.of(transfer)).getFirst();
	}

	Paged<TransferDetails> details(Paged<Transfer> page) {
		List<TransferDetails> items = details(page.items());
		return new Paged<>(items, page.page(), page.size(), page.totalItems());
	}

	private List<TransferDetails> details(List<Transfer> transfers) {
		Set<UUID> sourceIds = transfers.stream().map(Transfer::sourceAccountId).collect(Collectors.toSet());
		Map<UUID, String> masked = maskedNumbers.find(sourceIds);
		return transfers.stream()
			.map(transfer -> new TransferDetails(transfer, requireMasked(masked, transfer)))
			.toList();
	}

	private static String requireMasked(Map<UUID, String> masked, Transfer transfer) {
		String number = masked.get(transfer.sourceAccountId());
		if (number == null) {
			// The foreign key of the table makes this impossible: if it happens, the data is inconsistent.
			throw new IllegalStateException("The source account of transfer " + transfer.id() + " does not exist");
		}
		return number;
	}

}

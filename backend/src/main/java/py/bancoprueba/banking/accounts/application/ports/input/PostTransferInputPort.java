package py.bancoprueba.banking.accounts.application.ports.input;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.ports.output.LedgerEntryOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.PostTransferUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;
import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.exception.InsufficientFundsException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;
import py.bancoprueba.banking.accounts.domain.vo.EntryType;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.accounts.domain.vo.PostingResult;

/**
 * Use case: post a transfer (D7). {@code REQUIRED} joins the transaction of the caller. The two business
 * exceptions are thrown before anything is written, so they do not mark the caller's transaction for rollback
 * ({@code noRollbackFor}): the caller can catch them, record a rejected transfer and commit.
 */
@Service
@Transactional(propagation = Propagation.REQUIRED,
		noRollbackFor = { InsufficientFundsException.class, CurrencyMismatchException.class })
public class PostTransferInputPort implements PostTransferUseCase {

	static final int MAX_DESCRIPTION = 140;

	private static final String SEPARATOR = " · ";

	private final AccountOutputPort accounts;

	private final LedgerEntryOutputPort entries;

	private final Clock clock;

	public PostTransferInputPort(AccountOutputPort accounts, LedgerEntryOutputPort entries, Clock clock) {
		this.accounts = accounts;
		this.entries = entries;
		this.clock = clock;
	}

	@Override
	public PostingResult post(UUID sourceId, UUID destinationId, Money amount, UUID transferId, String description) {
		Objects.requireNonNull(sourceId, "sourceId");
		Objects.requireNonNull(destinationId, "destinationId");
		Objects.requireNonNull(amount, "amount");
		Objects.requireNonNull(transferId, "transferId");
		if (sourceId.equals(destinationId)) {
			throw new IllegalArgumentException("Source and destination must be different accounts");
		}
		if (amount.isZero()) {
			throw new InvalidMoneyException("The amount of a transfer must be greater than zero");
		}
		// One fixed order for everybody (UUID.compareTo): two transfers A->B and B->A lock A first, never in a cycle.
		List<UUID> lockOrder = sourceId.compareTo(destinationId) < 0 ? List.of(sourceId, destinationId)
				: List.of(destinationId, sourceId);
		List<Account> locked = accounts.lockInOrder(lockOrder);
		Account source = pick(locked, sourceId);
		Account destination = pick(locked, destinationId);

		// The balances were read under the lock: the debit is checked against the real balance.
		Account debited = source.debit(amount);
		Account credited = destination.credit(amount);
		accounts.updateBalance(debited);
		accounts.updateBalance(credited);

		Instant now = clock.instant();
		LedgerEntry debit = new LedgerEntry(UUID.randomUUID(), source.id(), EntryType.DEBIT, amount,
				debited.balance(), describe("Transferencia a " + destination.number().masked(), description),
				destination.number(), destination.id(), transferId, now);
		LedgerEntry credit = new LedgerEntry(UUID.randomUUID(), destination.id(), EntryType.CREDIT, amount,
				credited.balance(), describe("Transferencia de " + source.number().masked(), description),
				source.number(), source.id(), transferId, now);
		entries.append(debit);
		entries.append(credit);
		return new PostingResult(debited, credited, debit, credit);
	}

	private static Account pick(List<Account> locked, UUID id) {
		return locked.stream().filter(account -> account.id().equals(id)).findFirst().orElseThrow();
	}

	/** The fixed text plus what the customer wrote, cut to the 140 characters of the column. */
	static String describe(String fixed, String customerDescription) {
		if (customerDescription == null || customerDescription.isBlank()) {
			return fixed;
		}
		String full = fixed + SEPARATOR + customerDescription.strip();
		if (full.length() <= MAX_DESCRIPTION) {
			return full;
		}
		int end = MAX_DESCRIPTION;
		if (Character.isHighSurrogate(full.charAt(end - 1))) {
			end--;
		}
		return full.substring(0, end);
	}

}

package py.bancoprueba.banking.accounts.application.ports.input;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.ports.output.BusinessCalendar;
import py.bancoprueba.banking.accounts.application.ports.output.LedgerEntryOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.application.usecases.ListAccountEntriesUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.DateRange;
import py.bancoprueba.banking.accounts.domain.vo.EntryPage;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;

/**
 * Use case: list the entries of an account. Ownership and the audit of foreign access come from
 * {@link GetCustomerAccountUseCase}, so the rule is not duplicated (a foreign account is a 404 and is audited).
 * The days of the range are turned into instants in Paraguay time: {@code from} is the start of its day and
 * {@code to} is the start of the day after, exclusive, so the whole last day is included.
 */
@Service
@Transactional(readOnly = true)
public class ListAccountEntriesInputPort implements ListAccountEntriesUseCase {

	private final GetCustomerAccountUseCase getAccount;

	private final LedgerEntryOutputPort entries;

	private final BusinessCalendar calendar;

	public ListAccountEntriesInputPort(GetCustomerAccountUseCase getAccount, LedgerEntryOutputPort entries,
			BusinessCalendar calendar) {
		this.getAccount = getAccount;
		this.entries = entries;
		this.calendar = calendar;
	}

	@Override
	public EntryPage list(UUID customerId, UUID accountId, DateRange range, PageRequest pageRequest) {
		Account account = getAccount.get(customerId, accountId);
		Instant from = range.from() == null ? null : calendar.startOfDay(range.from());
		Instant to = range.to() == null ? null : calendar.startOfDay(range.to().plusDays(1));
		return entries.findPage(account.id(), account.balance().currency(), from, to, pageRequest);
	}

}

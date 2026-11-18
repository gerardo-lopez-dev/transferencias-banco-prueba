package py.bancoprueba.banking.accounts.framework.adapters.output.mssql;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import jakarta.persistence.EntityManager;

import py.bancoprueba.banking.accounts.application.ports.output.LedgerEntryOutputPort;
import py.bancoprueba.banking.accounts.domain.entity.LedgerEntry;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.EntryPage;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.AccountData;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.LedgerEntryData;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.mappers.LedgerEntryMapper;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository.AccountRepository;
import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository.LedgerEntryRepository;

@Repository
class LedgerEntryMssqlAdapter implements LedgerEntryOutputPort {

	/** Most recent first; the id breaks ties so the order is stable between pages. */
	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));

	/** Open ends of the filter: the whole DATETIME2 range, so the query never binds a null (SQL Server cannot type it). */
	private static final LocalDateTime MIN = LocalDateTime.of(1, 1, 1, 0, 0);

	private static final LocalDateTime MAX = LocalDateTime.of(9999, 12, 31, 0, 0);

	private final LedgerEntryRepository entries;

	private final AccountRepository accounts;

	private final EntityManager entityManager;

	LedgerEntryMssqlAdapter(LedgerEntryRepository entries, AccountRepository accounts, EntityManager entityManager) {
		this.entries = entries;
		this.accounts = accounts;
		this.entityManager = entityManager;
	}

	@Override
	public void append(LedgerEntry entry) {
		// persist, not save: the id is assigned by us, and save() would run a SELECT first to decide insert or merge.
		entityManager.persist(new LedgerEntryData(entry.id(), entry.accountId(), entry.type().name(),
				entry.amount().amount(), entry.balanceAfter().amount(), entry.description(),
				entry.counterpartyAccountId(), entry.transferId(), utc(entry.occurredAt(), MIN)));
		entityManager.flush();
	}

	@Override
	public EntryPage findPage(UUID accountId, Currency currency, Instant fromInclusive, Instant toExclusive,
			py.bancoprueba.banking.accounts.domain.vo.PageRequest pageRequest) {
		Page<LedgerEntryData> page = entries.findByAccountIdAndOccurredAtGreaterThanEqualAndOccurredAtLessThan(
				accountId, utc(fromInclusive, MIN), utc(toExclusive, MAX),
				PageRequest.of(pageRequest.page(), pageRequest.size(), NEWEST_FIRST));
		Map<UUID, AccountNumber> counterparties = counterpartyNumbers(page.getContent());
		List<LedgerEntry> items = page.getContent()
			.stream()
			.map(data -> LedgerEntryMapper.toDomain(data, currency, counterparties))
			.toList();
		return new EntryPage(items, pageRequest.page(), pageRequest.size(), page.getTotalElements());
	}

	/** One query for all the counterpart accounts of the page, instead of one per row. */
	private Map<UUID, AccountNumber> counterpartyNumbers(List<LedgerEntryData> rows) {
		Set<UUID> ids = rows.stream()
			.map(LedgerEntryData::getCounterpartyAccountId)
			.filter(Objects::nonNull)
			.collect(Collectors.toSet());
		if (ids.isEmpty()) {
			return Map.of();
		}
		return accounts.findAllById(ids)
			.stream()
			.collect(Collectors.toMap(AccountData::getId, account -> new AccountNumber(account.getAccountNumber()),
					(first, second) -> first, HashMap::new));
	}

	private static LocalDateTime utc(Instant instant, LocalDateTime open) {
		return instant == null ? open : LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
	}

}

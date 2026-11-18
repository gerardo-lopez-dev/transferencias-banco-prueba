package py.bancoprueba.banking.accounts.framework.adapters.output.mssql.repository;

import java.time.LocalDateTime;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.accounts.framework.adapters.output.mssql.data.LedgerEntryData;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntryData, UUID> {

	/** Entries with {@code from <= occurredAt < to}. The sort comes in the {@link Pageable}. */
	Page<LedgerEntryData> findByAccountIdAndOccurredAtGreaterThanEqualAndOccurredAtLessThan(UUID accountId,
			LocalDateTime from, LocalDateTime to, Pageable pageable);

}

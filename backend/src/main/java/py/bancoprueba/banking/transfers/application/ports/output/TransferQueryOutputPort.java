package py.bancoprueba.banking.transfers.application.ports.output;

import java.time.Instant;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Paged;

/** Outbound port: the read-only lists of transfers (offset pagination, like the ledger entries: ADR-029). */
public interface TransferQueryOutputPort {

	/** The transfers of a customer, newest first: {@code created_at} descending, then {@code id} descending. */
	Paged<Transfer> findByCustomer(UUID customerId, PageRequest pageRequest);

	/**
	 * The transfers of every customer inside the window, newest first: the {@code COMPLETADA} and {@code REVERSADA}
	 * ones completed at or after {@code since}, plus the {@code RECHAZADA} ones created at or after {@code since}
	 * (a rejected transfer has no completion date). Ordered by completion date (creation date when there is none)
	 * descending, then by {@code id} descending.
	 */
	Paged<Transfer> findRecent(Instant since, PageRequest pageRequest);

}

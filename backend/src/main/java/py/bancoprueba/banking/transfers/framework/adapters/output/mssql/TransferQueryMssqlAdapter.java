package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import py.bancoprueba.banking.transfers.application.ports.output.TransferQueryOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Paged;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.TransferData;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers.TransferMapper;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository.TransferRepository;

/** Read-only lists of transfers, with offset pagination and a stable order (the id breaks ties). */
@Repository
class TransferQueryMssqlAdapter implements TransferQueryOutputPort {

	private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

	private final TransferRepository repository;

	TransferQueryMssqlAdapter(TransferRepository repository) {
		this.repository = repository;
	}

	@Override
	public Paged<Transfer> findByCustomer(UUID customerId, py.bancoprueba.banking.accounts.domain.vo.PageRequest pageRequest) {
		Page<TransferData> page = repository.findByCustomerId(customerId,
				PageRequest.of(pageRequest.page(), pageRequest.size(), NEWEST_FIRST));
		return toPaged(page, pageRequest);
	}

	@Override
	public Paged<Transfer> findRecent(Instant since, py.bancoprueba.banking.accounts.domain.vo.PageRequest pageRequest) {
		// The order is inside the query (it sorts by an expression), so the Pageable carries no sort.
		Page<TransferData> page = repository.findRecent(TransferMapper.utc(since),
				PageRequest.of(pageRequest.page(), pageRequest.size()));
		return toPaged(page, pageRequest);
	}

	private static Paged<Transfer> toPaged(Page<TransferData> page,
			py.bancoprueba.banking.accounts.domain.vo.PageRequest pageRequest) {
		return new Paged<>(page.getContent().stream().map(TransferMapper::toDomain).toList(), pageRequest.page(),
				pageRequest.size(), page.getTotalElements());
	}

}

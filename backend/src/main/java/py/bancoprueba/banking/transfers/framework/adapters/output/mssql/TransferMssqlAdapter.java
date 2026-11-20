package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.transfers.application.ports.output.TransferOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.TransferData;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers.TransferMapper;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository.TransferRepository;

@Repository
class TransferMssqlAdapter implements TransferOutputPort {

	private final TransferRepository repository;

	private final EntityManager entityManager;

	TransferMssqlAdapter(TransferRepository repository, EntityManager entityManager) {
		this.repository = repository;
		this.entityManager = entityManager;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void insert(Transfer transfer) {
		// persist, not save: the id is ours, and save() would first SELECT to decide between insert and merge.
		entityManager.persist(TransferMapper.toData(transfer));
		entityManager.flush();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void update(Transfer transfer) {
		TransferData data = repository.findById(transfer.id())
			.orElseThrow(() -> new IllegalStateException("The transfer to update does not exist"));
		data.applyOutcome(transfer.status().name(), TransferMapper.reason(transfer),
				TransferMapper.utcOrNull(transfer.completedAt()), TransferMapper.utcOrNull(transfer.reversedAt()),
				transfer.reversedBy(), transfer.reversalReason(), TransferMapper.rateId(transfer),
				TransferMapper.rate(transfer), TransferMapper.side(transfer), TransferMapper.credited(transfer),
				TransferMapper.creditedCurrency(transfer));
		repository.saveAndFlush(data);
	}

	@Override
	public Optional<Transfer> findById(UUID id) {
		return repository.findById(id).map(TransferMapper::toDomain);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<Transfer> lockById(UUID id) {
		Optional<TransferData> locked = repository.findByIdForUpdate(id);
		// A row already loaded in this transaction keeps its old state in memory: re-read it under the lock.
		locked.ifPresent(entityManager::refresh);
		return locked.map(TransferMapper::toDomain);
	}

}

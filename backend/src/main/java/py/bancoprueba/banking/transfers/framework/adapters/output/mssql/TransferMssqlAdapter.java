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
				transfer.completedAt() == null ? null : TransferMapper.utc(transfer.completedAt()));
		repository.saveAndFlush(data);
	}

	@Override
	public Optional<Transfer> findById(UUID id) {
		return repository.findById(id).map(TransferMapper::toDomain);
	}

}

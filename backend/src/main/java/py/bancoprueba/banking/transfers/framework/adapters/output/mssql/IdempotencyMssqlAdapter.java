package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.transfers.application.ports.output.IdempotencyOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.IdempotencyRecord;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.domain.vo.RequestFingerprint;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.IdempotencyKeyId;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers.TransferMapper;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository.IdempotencyKeyRepository;

/**
 * SQL Server adapter of the idempotency keys. A duplicate key is detected WITHOUT an exception: a PK violation
 * would mark the transaction rollback-only and leave the persistence context broken. Instead, the insert is
 * {@code INSERT ... SELECT ... WHERE NOT EXISTS (SELECT ... WITH (UPDLOCK, HOLDLOCK))}: the check locks the key
 * range, so a second request with the same key WAITS for the first one to finish and then inserts 0 rows. The
 * primary key stays in the table as the safety net.
 */
@Repository
class IdempotencyMssqlAdapter implements IdempotencyOutputPort {

	private static final String INSERT_IF_ABSENT = """
			INSERT INTO transfers.tbq_idempotency_keys (customer_id, idempotency_key, fingerprint, transfer_id, created_at)
			SELECT :customerId, :key, :fingerprint, :transferId, :createdAt
			WHERE NOT EXISTS (
				SELECT 1 FROM transfers.tbq_idempotency_keys WITH (UPDLOCK, HOLDLOCK, ROWLOCK)
				WHERE customer_id = :customerId AND idempotency_key = :key)
			""";

	private final IdempotencyKeyRepository repository;

	private final EntityManager entityManager;

	IdempotencyMssqlAdapter(IdempotencyKeyRepository repository, EntityManager entityManager) {
		this.repository = repository;
		this.entityManager = entityManager;
	}

	@Override
	public Optional<IdempotencyRecord> find(UUID customerId, IdempotencyKey key) {
		return repository.findById(new IdempotencyKeyId(customerId, key.value()))
			.map(data -> new IdempotencyRecord(data.getId().customerId(), new IdempotencyKey(data.getId().idempotencyKey()),
					new RequestFingerprint(data.getFingerprint().strip()), data.getTransferId(),
					data.getCreatedAt().toInstant(ZoneOffset.UTC)));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public InsertResult insert(IdempotencyRecord record) {
		int rows = entityManager.createNativeQuery(INSERT_IF_ABSENT)
			.setParameter("customerId", record.customerId())
			.setParameter("key", record.key().value())
			.setParameter("fingerprint", record.fingerprint().value())
			.setParameter("transferId", record.transferId())
			.setParameter("createdAt", TransferMapper.utc(record.createdAt()))
			.executeUpdate();
		return rows == 1 ? new InsertResult.Inserted() : new InsertResult.AlreadyExists();
	}

}

package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.shared.events.TransferEventMessage;
import py.bancoprueba.banking.transfers.application.ports.output.OutboxOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.OutboxEvent;
import py.bancoprueba.banking.transfers.domain.vo.OutboxStatus;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.OutboxData;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers.TransferMapper;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

/**
 * SQL Server adapter of the outbox. The batch is read with {@code UPDLOCK, READPAST, ROWLOCK}: UPDLOCK keeps the rows
 * for this transaction only, and READPAST makes another relay SKIP them instead of waiting, so two relays share the
 * work and never publish the same event. All SQL is parameterized. The payload is the JSON of the event contract.
 */
@Repository
class OutboxMssqlAdapter implements OutboxOutputPort {

	private static final String LOCK_DUE = """
			SELECT TOP (:batch) * FROM transfers.tbq_outbox WITH (UPDLOCK, READPAST, ROWLOCK)
			WHERE status = 'PENDING' AND next_attempt_at <= :now
			ORDER BY created_at, id
			""";

	private final OutboxRepository repository;

	private final EntityManager entityManager;

	private final JsonMapper json;

	OutboxMssqlAdapter(OutboxRepository repository, EntityManager entityManager, JsonMapper json) {
		this.repository = repository;
		this.entityManager = entityManager;
		this.json = json;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void append(OutboxEvent event) {
		entityManager.persist(new OutboxData(event.id(), event.aggregateId(), event.message().type().name(),
				json.writeValueAsString(event.message()), event.status().name(), event.attempts(),
				TransferMapper.utc(event.nextAttemptAt()), event.lastError(), TransferMapper.utc(event.createdAt()),
				TransferMapper.utcOrNull(event.publishedAt())));
		entityManager.flush();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public List<OutboxEvent> lockDue(Instant now, int batchSize) {
		List<OutboxData> rows = entityManager.createNativeQuery(LOCK_DUE, OutboxData.class)
			.setParameter("batch", batchSize)
			.setParameter("now", TransferMapper.utc(now))
			.getResultList();
		return rows.stream().map(this::toDomain).toList();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void update(OutboxEvent event) {
		// The row was loaded (and is locked) by lockDue in this transaction: this is the same managed entity.
		OutboxData data = repository.findById(event.id())
			.orElseThrow(() -> new IllegalStateException("The outbox event to update does not exist"));
		data.applyDelivery(event.status().name(), event.attempts(), TransferMapper.utc(event.nextAttemptAt()),
				event.lastError(), TransferMapper.utcOrNull(event.publishedAt()));
		repository.saveAndFlush(data);
	}

	@Override
	@Transactional(readOnly = true)
	public long countPending() {
		return repository.countByStatus(OutboxStatus.PENDING.name());
	}

	private OutboxEvent toDomain(OutboxData data) {
		return new OutboxEvent(data.getId(), data.getAggregateId(),
				json.readValue(data.getPayload(), TransferEventMessage.class), OutboxStatus.valueOf(data.getStatus()),
				data.getAttempts(), TransferMapper.instant(data.getNextAttemptAt()), data.getLastError(),
				TransferMapper.instant(data.getCreatedAt()), data.getPublishedAt() == null ? null
						: TransferMapper.instant(data.getPublishedAt()));
	}

}

package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.TransferData;

public interface TransferRepository extends JpaRepository<TransferData, UUID> {

	/** Row lock until the end of the transaction. On SQL Server Hibernate sends {@code WITH (UPDLOCK, HOLDLOCK, ROWLOCK)}. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from TransferData t where t.id = :id")
	Optional<TransferData> findByIdForUpdate(@Param("id") UUID id);

	/** The transfers of a customer. The order comes in the {@link Pageable}. */
	Page<TransferData> findByCustomerId(UUID customerId, Pageable pageable);

	/**
	 * The recent transfers of every customer (D6): the completed or reversed ones by completion date and the rejected
	 * ones by creation date (they have no completion date). Parameterized; the order is fixed here.
	 */
	@Query(value = """
			select t from TransferData t
			where (t.status in ('COMPLETADA', 'REVERSADA') and t.completedAt >= :since)
			   or (t.status = 'RECHAZADA' and t.createdAt >= :since)
			order by coalesce(t.completedAt, t.createdAt) desc, t.id desc
			""", countQuery = """
			select count(t) from TransferData t
			where (t.status in ('COMPLETADA', 'REVERSADA') and t.completedAt >= :since)
			   or (t.status = 'RECHAZADA' and t.createdAt >= :since)
			""")
	Page<TransferData> findRecent(@Param("since") LocalDateTime since, Pageable pageable);

}

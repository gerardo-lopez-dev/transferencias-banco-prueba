package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.OutboxData;

public interface OutboxRepository extends JpaRepository<OutboxData, UUID> {

	/** How many events have that status (derived query: parameterized). */
	long countByStatus(String status);

}

package py.bancoprueba.banking.notifications.framework.adapters.output.mssql.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import py.bancoprueba.banking.notifications.framework.adapters.output.mssql.data.NotificationData;

public interface NotificationRepository extends JpaRepository<NotificationData, UUID> {

	/** The latest notices of one customer (derived query: parameterized). The size comes in the {@link Pageable}. */
	List<NotificationData> findByCustomerIdOrderByCreatedAtDescIdDesc(UUID customerId, Pageable pageable);

}

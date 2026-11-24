package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.ExchangeRateData;

public interface ExchangeRateRepository extends JpaRepository<ExchangeRateData, UUID> {

	/** The rate in force: the latest {@code valid_from} not after {@code now} (UTC). Parameterized, top 1. */
	@Query("""
			select r from ExchangeRateData r
			where r.validFrom = (select max(x.validFrom) from ExchangeRateData x where x.validFrom <= :now)
			""")
	Optional<ExchangeRateData> findCurrent(@Param("now") LocalDateTime now);

}

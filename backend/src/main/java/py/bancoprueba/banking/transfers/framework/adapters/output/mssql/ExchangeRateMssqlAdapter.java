package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import py.bancoprueba.banking.transfers.application.ports.output.ExchangeRateOutputPort;
import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.ExchangeRateData;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers.ExchangeRateMapper;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.repository.ExchangeRateRepository;

/** Reads the rate in force. {@code valid_from} is a UTC instant, compared with the UTC time of the operation (D1). */
@Repository
class ExchangeRateMssqlAdapter implements ExchangeRateOutputPort {

	private final ExchangeRateRepository repository;

	ExchangeRateMssqlAdapter(ExchangeRateRepository repository) {
		this.repository = repository;
	}

	@Override
	public Optional<ExchangeRate> currentAt(Instant now) {
		return repository.findCurrent(ExchangeRateMapper.utc(now)).map(ExchangeRateMapper::toDomain);
	}

}

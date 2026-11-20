package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.ExchangeRateData;

/** Maps the persistence model ({@link ExchangeRateData}) to the domain {@link ExchangeRate}. */
public final class ExchangeRateMapper {

	private ExchangeRateMapper() {
	}

	public static ExchangeRate toDomain(ExchangeRateData data) {
		return new ExchangeRate(data.getId(), data.getBuyRate(), data.getSellRate(),
				data.getValidFrom().toInstant(ZoneOffset.UTC));
	}

	/** The UTC wall-clock time of an instant, as the DATETIME2 column stores it. */
	public static LocalDateTime utc(Instant instant) {
		return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
	}

}

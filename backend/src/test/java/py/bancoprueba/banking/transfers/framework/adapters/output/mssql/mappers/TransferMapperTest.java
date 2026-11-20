package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;
import py.bancoprueba.banking.transfers.domain.vo.RateSide;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.TransferData;

/** The five conversion columns map to {@code Transfer.conversion} and back; all null means no conversion. */
class TransferMapperTest {

	private static final Instant CREATED = Instant.parse("2026-11-18T10:15:30.123Z");

	private static final Instant DONE = Instant.parse("2026-11-18T10:15:31.456Z");

	private static final ExchangeRate RATE = new ExchangeRate(UUID.randomUUID(), new BigDecimal("7300"),
			new BigDecimal("7400"), CREATED);

	private static Transfer pending(Money amount) {
		return Transfer.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "4321",
				amount, null, CREATED);
	}

	@Test
	void aConvertedTransferKeepsItsFiveColumnsBothWays() {
		Money amount = new Money(new BigDecimal("1500000"), Currency.PYG);
		Transfer converted = pending(amount).complete(DONE, RATE.convert(amount, Currency.USD));

		TransferData data = TransferMapper.toData(converted);

		assertThat(data.getExchangeRateId()).isEqualTo(RATE.id());
		assertThat(data.getExchangeRate()).isEqualByComparingTo("7400");
		assertThat(data.getRateSide()).isEqualTo("SELL");
		assertThat(data.getCreditedAmount()).isEqualByComparingTo("202.70");
		assertThat(data.getCreditedCurrency()).isEqualTo("USD");
		assertThat(TransferMapper.toDomain(data)).isEqualTo(converted);
		assertThat(TransferMapper.toDomain(data).conversion().side()).isEqualTo(RateSide.SELL);
	}

	@Test
	void aTransferInTheSameCurrencyHasAllFiveColumnsNull() {
		Money amount = new Money(new BigDecimal("1500000"), Currency.PYG);
		Transfer plain = pending(amount).complete(DONE);

		TransferData data = TransferMapper.toData(plain);

		assertThat(data.getExchangeRateId()).isNull();
		assertThat(data.getExchangeRate()).isNull();
		assertThat(data.getRateSide()).isNull();
		assertThat(data.getCreditedAmount()).isNull();
		assertThat(data.getCreditedCurrency()).isNull();
		assertThat(TransferMapper.toDomain(data).conversion()).isNull();
		assertThat(TransferMapper.toDomain(data)).isEqualTo(plain);
	}

}

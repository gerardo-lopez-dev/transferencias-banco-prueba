package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Row of {@code transfers.tbq_exchange_rates}, read only (rates are loaded by the bank with SQL). The pair columns
 * are not mapped: a CHECK of the table keeps them at USD / PYG.
 */
@Entity
@Immutable
@Table(schema = "transfers", name = "tbq_exchange_rates")
public class ExchangeRateData {

	@Id
	private UUID id;

	@Column(name = "buy_rate", nullable = false, precision = 19, scale = 6)
	private BigDecimal buyRate;

	@Column(name = "sell_rate", nullable = false, precision = 19, scale = 6)
	private BigDecimal sellRate;

	/** UTC wall-clock time, matching the DATETIME2 column. */
	@Column(name = "valid_from", nullable = false)
	private LocalDateTime validFrom;

	protected ExchangeRateData() {
	}

	public UUID getId() {
		return id;
	}

	public BigDecimal getBuyRate() {
		return buyRate;
	}

	public BigDecimal getSellRate() {
		return sellRate;
	}

	public LocalDateTime getValidFrom() {
		return validFrom;
	}

}

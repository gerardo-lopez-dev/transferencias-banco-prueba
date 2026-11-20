package py.bancoprueba.banking.transfers.framework.adapters.output.mssql.mappers;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.RateSide;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;
import py.bancoprueba.banking.transfers.framework.adapters.output.mssql.data.TransferData;

/** Maps the persistence model ({@link TransferData}) to the domain {@link Transfer} and back. */
public final class TransferMapper {

	private TransferMapper() {
	}

	public static Transfer toDomain(TransferData data) {
		return new Transfer(data.getId(), data.getCustomerId(), data.getSourceAccountId(),
				data.getDestinationAccountId(), data.getDestinationLast4(),
				new Money(data.getAmount(), Currency.valueOf(data.getCurrency())), data.getDescription(),
				TransferStatus.valueOf(data.getStatus()),
				data.getRejectionReason() == null ? null : RejectionReason.valueOf(data.getRejectionReason()),
				data.getCreatedAt().toInstant(ZoneOffset.UTC),
				data.getCompletedAt() == null ? null : data.getCompletedAt().toInstant(ZoneOffset.UTC),
				data.getReversedAt() == null ? null : data.getReversedAt().toInstant(ZoneOffset.UTC),
				data.getReversedBy(), data.getReversalReason(), conversion(data));
	}

	public static TransferData toData(Transfer transfer) {
		return new TransferData(transfer.id(), transfer.customerId(), transfer.sourceAccountId(),
				transfer.destinationAccountId(), transfer.destinationLast4(), transfer.amount().amount(),
				transfer.amount().currency().name(), transfer.description(), transfer.status().name(),
				reason(transfer), utc(transfer.createdAt()), utcOrNull(transfer.completedAt()),
				utcOrNull(transfer.reversedAt()), transfer.reversedBy(), transfer.reversalReason(), rateId(transfer), rate(transfer), side(transfer),
				credited(transfer), creditedCurrency(transfer));
	}

	/** The five conversion columns are all null (same currency) or all present. */
	private static Conversion conversion(TransferData data) {
		if (data.getExchangeRateId() == null) {
			return null;
		}
		return new Conversion(data.getExchangeRateId(), data.getExchangeRate(), RateSide.valueOf(data.getRateSide()),
				new Money(data.getCreditedAmount(), Currency.valueOf(data.getCreditedCurrency())));
	}

	public static UUID rateId(Transfer transfer) {
		return transfer.conversion() == null ? null : transfer.conversion().rateId();
	}

	public static BigDecimal rate(Transfer transfer) {
		return transfer.conversion() == null ? null : transfer.conversion().rate();
	}

	public static String side(Transfer transfer) {
		return transfer.conversion() == null ? null : transfer.conversion().side().name();
	}

	public static BigDecimal credited(Transfer transfer) {
		return transfer.conversion() == null ? null : transfer.conversion().credited().amount();
	}

	public static String creditedCurrency(Transfer transfer) {
		return transfer.conversion() == null ? null : transfer.conversion().credited().currency().name();
	}

	/** The UTC wall-clock time of a DATETIME2 column, as an instant. */
	public static Instant instant(LocalDateTime utc) {
		return utc.toInstant(ZoneOffset.UTC);
	}

	public static String reason(Transfer transfer) {
		return transfer.rejectionReason() == null ? null : transfer.rejectionReason().name();
	}

	public static LocalDateTime utcOrNull(Instant instant) {
		return instant == null ? null : utc(instant);
	}

	/** DATETIME2(3) keeps milliseconds: the instant is cut to them, in UTC. */
	public static LocalDateTime utc(Instant instant) {
		return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
	}

}

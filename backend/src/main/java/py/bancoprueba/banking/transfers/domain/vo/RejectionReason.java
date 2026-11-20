package py.bancoprueba.banking.transfers.domain.vo;

/**
 * Why a well-formed transfer was rejected by a business rule (D3). The names are also the {@code code} of the
 * problem+json answer. A rejected transfer moves no money and does not count for the daily limit.
 */
public enum RejectionReason {
	INSUFFICIENT_FUNDS, DAILY_LIMIT_EXCEEDED, DESTINATION_NOT_FOUND, DESTINATION_INACTIVE, SAME_ACCOUNT,
	CURRENCY_MISMATCH, SOURCE_INACTIVE, EXCHANGE_RATE_UNAVAILABLE, AMOUNT_TOO_SMALL
}

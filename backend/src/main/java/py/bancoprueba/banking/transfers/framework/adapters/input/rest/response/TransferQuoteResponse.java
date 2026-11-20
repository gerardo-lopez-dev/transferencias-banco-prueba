package py.bancoprueba.banking.transfers.framework.adapters.input.rest.response;

import py.bancoprueba.banking.transfers.application.usecases.QuoteResult;

/**
 * The estimate of a transfer: amounts as text with the scale of their currency, the rate as text without trailing
 * zeros. {@code exchangeRate} and {@code rateSide} are {@code null} in the same currency.
 */
public record TransferQuoteResponse(String destinationMaskedNumber, String destinationCurrency, String amount,
		String currency, String creditedAmount, String exchangeRate, String rateSide) {

	public static TransferQuoteResponse from(QuoteResult.Priced priced) {
		return new TransferQuoteResponse(priced.destinationMaskedNumber(), priced.destinationCurrency().name(),
				priced.amount().amount().toPlainString(), priced.amount().currency().name(),
				priced.credited().amount().toPlainString(),
				priced.conversion() == null ? null : TransferResponse.rateText(priced.conversion().rate()),
				priced.conversion() == null ? null : priced.conversion().side().name());
	}

}

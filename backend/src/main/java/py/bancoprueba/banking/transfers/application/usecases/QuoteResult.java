package py.bancoprueba.banking.transfers.application.usecases;

import java.util.Objects;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/** How a quote ended. The controller maps them to 200 and to 422 (without a transfer id: nothing is recorded). */
public sealed interface QuoteResult {

	/**
	 * The transfer would go ahead. {@code conversion} is {@code null} in the same currency, and then {@code credited}
	 * equals {@code amount}.
	 */
	record Priced(String destinationMaskedNumber, Currency destinationCurrency, Money amount, Money credited,
			Conversion conversion) implements QuoteResult {

		public Priced {
			Objects.requireNonNull(destinationMaskedNumber, "destinationMaskedNumber");
			Objects.requireNonNull(destinationCurrency, "destinationCurrency");
			Objects.requireNonNull(amount, "amount");
			Objects.requireNonNull(credited, "credited");
		}

	}

	/** A business rule would stop the transfer. */
	record Refused(RejectionReason reason) implements QuoteResult {

		public Refused {
			Objects.requireNonNull(reason, "reason");
		}

	}

}

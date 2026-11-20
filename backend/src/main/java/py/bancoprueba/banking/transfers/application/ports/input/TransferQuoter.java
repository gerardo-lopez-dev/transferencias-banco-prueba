package py.bancoprueba.banking.transfers.application.ports.input;

import java.time.Instant;
import java.util.Objects;

import org.springframework.stereotype.Service;

import py.bancoprueba.banking.accounts.application.usecases.FindAccountByNumberUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.AccountStatus;
import py.bancoprueba.banking.accounts.domain.vo.AccountSummary;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.application.ports.output.ExchangeRateOutputPort;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * The rules that need no lock, in one place for the transfer and for its quote (D4): the destination exists, it is
 * not the source, both accounts are active and, when the currencies differ, there is a rate and the converted amount
 * is not zero. Read only: it takes no lock and writes nothing.
 */
@Service
public class TransferQuoter {

	private final FindAccountByNumberUseCase destinations;

	private final ExchangeRateOutputPort rates;

	public TransferQuoter(FindAccountByNumberUseCase destinations, ExchangeRateOutputPort rates) {
		this.destinations = destinations;
		this.rates = rates;
	}

	/** Either the destination with what it would receive, or the first rule that is broken. */
	public sealed interface Quote {

		/**
		 * The transfer can go ahead. {@code conversion} is {@code null} in the same currency, and then {@code credited}
		 * equals the amount.
		 */
		record Priced(AccountSummary destination, Money credited, Conversion conversion) implements Quote {

			public Priced {
				Objects.requireNonNull(destination, "destination");
				Objects.requireNonNull(credited, "credited");
			}

		}

		/** The first broken rule. {@code destination} is {@code null} when the account does not exist. */
		record Refused(RejectionReason reason, AccountSummary destination) implements Quote {

			public Refused {
				Objects.requireNonNull(reason, "reason");
			}

		}

	}

	public Quote quote(Account source, AccountNumber destinationNumber, Money amount, Instant now) {
		return destinations.find(destinationNumber)
				.map(destination -> quote(source, destination, amount, now))
				.orElseGet(() -> new Quote.Refused(RejectionReason.DESTINATION_NOT_FOUND, null));
	}

	private Quote quote(Account source, AccountSummary destination, Money amount, Instant now) {
		if (destination.id().equals(source.id())) {
			return new Quote.Refused(RejectionReason.SAME_ACCOUNT, destination);
		}
		if (!destination.isActive()) {
			return new Quote.Refused(RejectionReason.DESTINATION_INACTIVE, destination);
		}
		if (source.status() != AccountStatus.ACTIVE) {
			return new Quote.Refused(RejectionReason.SOURCE_INACTIVE, destination);
		}
		if (destination.currency() == amount.currency()) {
			return new Quote.Priced(destination, amount, null);
		}
		return rates.currentAt(now)
				.map(rate -> priced(destination, rate.convert(amount, destination.currency())))
				.orElseGet(() -> new Quote.Refused(RejectionReason.EXCHANGE_RATE_UNAVAILABLE, destination));
	}

	/** A conversion that rounds to zero would credit nothing: it is refused instead. */
	private static Quote priced(AccountSummary destination, Conversion conversion) {
		if (conversion.credited().isZero()) {
			return new Quote.Refused(RejectionReason.AMOUNT_TOO_SMALL, destination);
		}
		return new Quote.Priced(destination, conversion.credited(), conversion);
	}

}

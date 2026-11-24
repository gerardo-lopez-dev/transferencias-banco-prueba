package py.bancoprueba.banking.transfers.application.ports.input;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.vo.AccountNumber;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.application.ports.input.TransferQuoter.Quote;
import py.bancoprueba.banking.transfers.application.usecases.QuoteResult;
import py.bancoprueba.banking.transfers.application.usecases.QuoteTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.QuoteTransferUseCase;

/**
 * Use case: price a transfer (D4). It reads the source like the transfer does (a foreign account is a 404, audited),
 * validates the amount the same way and asks the same {@link TransferQuoter}. It writes nothing.
 */
@Service
@Transactional(readOnly = true)
public class QuoteTransferInputPort implements QuoteTransferUseCase {

	private final GetCustomerAccountUseCase accounts;

	private final TransferQuoter quoter;

	private final Clock clock;

	QuoteTransferInputPort(GetCustomerAccountUseCase accounts, TransferQuoter quoter, Clock clock) {
		this.accounts = accounts;
		this.quoter = quoter;
		this.clock = clock;
	}

	@Override
	public QuoteResult quote(QuoteTransferCommand command) {
		Account source = accounts.get(command.customerId(), command.sourceAccountId());
		Money amount = TransferExecution.parseAmount(command.amount(), source.balance().currency());
		AccountNumber destination = new AccountNumber(command.destinationAccountNumber());
		Instant now = clock.instant();
		return switch (quoter.quote(source, destination, amount, now)) {
			case Quote.Priced priced -> new QuoteResult.Priced(priced.destination().number().masked(),
					priced.destination().currency(), amount, priced.credited(), priced.conversion());
			case Quote.Refused refused -> new QuoteResult.Refused(refused.reason());
		};
	}

}

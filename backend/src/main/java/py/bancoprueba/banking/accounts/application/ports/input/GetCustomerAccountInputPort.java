package py.bancoprueba.banking.accounts.application.ports.input;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import py.bancoprueba.banking.accounts.application.ports.output.AccountAccessAuditPort;
import py.bancoprueba.banking.accounts.application.ports.output.AccountOutputPort;
import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.domain.entity.Account;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;

/**
 * Use case: get one account of a customer. A missing account and another customer's account give the
 * same {@link AccountNotFoundException}, so the client cannot tell them apart (ADR-008). The foreign one
 * is audited first, because the bank must know about the attempt (CONSTITUTION §II.1).
 */
@Service
@Transactional(readOnly = true)
public class GetCustomerAccountInputPort implements GetCustomerAccountUseCase {

	private final AccountOutputPort accounts;

	private final AccountAccessAuditPort accessAudit;

	public GetCustomerAccountInputPort(AccountOutputPort accounts, AccountAccessAuditPort accessAudit) {
		this.accounts = accounts;
		this.accessAudit = accessAudit;
	}

	@Override
	public Account get(UUID customerId, UUID accountId) {
		Account account = accounts.findById(accountId).orElseThrow(AccountNotFoundException::new);
		if (!account.belongsTo(customerId)) {
			accessAudit.foreignAccountAccess(customerId, accountId);
			throw new AccountNotFoundException();
		}
		return account;
	}

}

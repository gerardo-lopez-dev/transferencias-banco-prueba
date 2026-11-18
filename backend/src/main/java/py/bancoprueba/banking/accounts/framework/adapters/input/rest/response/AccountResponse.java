package py.bancoprueba.banking.accounts.framework.adapters.input.rest.response;

import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.entity.Account;

/**
 * Account as the API shows it: the number masked and the balance as plain text with the scale of its
 * currency ("15000000", "2500.00"), never a JSON number.
 */
public record AccountResponse(UUID id, String maskedNumber, String currency, String balance, String status) {

	public static AccountResponse from(Account account) {
		return new AccountResponse(account.id(), account.number().masked(), account.balance().currency().name(),
				account.balance().amount().toPlainString(), account.status().name());
	}

}

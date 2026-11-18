package py.bancoprueba.banking.accounts.framework.adapters.input.rest;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.application.usecases.ListCustomerAccountsUseCase;
import py.bancoprueba.banking.accounts.framework.adapters.input.rest.response.AccountResponse;
import py.bancoprueba.banking.shared.framework.security.CurrentCustomer;

@RestController
@RequestMapping("/api/v1/accounts")
class AccountController {

	private final ListCustomerAccountsUseCase listAccounts;

	private final GetCustomerAccountUseCase getAccount;

	AccountController(ListCustomerAccountsUseCase listAccounts, GetCustomerAccountUseCase getAccount) {
		this.listAccounts = listAccounts;
		this.getAccount = getAccount;
	}

	@GetMapping
	List<AccountResponse> list(@AuthenticationPrincipal Jwt jwt) {
		return listAccounts.list(CurrentCustomer.id(jwt)).stream().map(AccountResponse::from).toList();
	}

	@GetMapping("/{id}")
	AccountResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return AccountResponse.from(getAccount.get(CurrentCustomer.id(jwt), id));
	}

}

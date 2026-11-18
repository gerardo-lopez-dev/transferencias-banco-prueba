package py.bancoprueba.banking.accounts.framework.adapters.input.rest;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import py.bancoprueba.banking.accounts.application.usecases.GetCustomerAccountUseCase;
import py.bancoprueba.banking.accounts.application.usecases.ListAccountEntriesUseCase;
import py.bancoprueba.banking.accounts.application.usecases.ListCustomerAccountsUseCase;
import py.bancoprueba.banking.accounts.domain.vo.DateRange;
import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.accounts.framework.adapters.input.rest.response.LedgerEntryPageResponse;
import py.bancoprueba.banking.accounts.framework.adapters.input.rest.response.AccountResponse;
import py.bancoprueba.banking.shared.framework.security.CurrentCustomer;

@RestController
@RequestMapping("/api/v1/accounts")
class AccountController {

	private final ListCustomerAccountsUseCase listAccounts;

	private final GetCustomerAccountUseCase getAccount;

	private final ListAccountEntriesUseCase listEntries;

	AccountController(ListCustomerAccountsUseCase listAccounts, GetCustomerAccountUseCase getAccount,
			ListAccountEntriesUseCase listEntries) {
		this.listAccounts = listAccounts;
		this.getAccount = getAccount;
		this.listEntries = listEntries;
	}

	@GetMapping
	List<AccountResponse> list(@AuthenticationPrincipal Jwt jwt) {
		return listAccounts.list(CurrentCustomer.id(jwt)).stream().map(AccountResponse::from).toList();
	}

	@GetMapping("/{id}")
	AccountResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return AccountResponse.from(getAccount.get(CurrentCustomer.id(jwt), id));
	}

	/** {@code from} and {@code to} are inclusive days (ISO, {@code YYYY-MM-DD}); the use case validates the range and the page. */
	@GetMapping("/{id}/entries")
	LedgerEntryPageResponse entries(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size) {
		return LedgerEntryPageResponse.from(
				listEntries.list(CurrentCustomer.id(jwt), id, new DateRange(from, to), new PageRequest(page, size)));
	}

}

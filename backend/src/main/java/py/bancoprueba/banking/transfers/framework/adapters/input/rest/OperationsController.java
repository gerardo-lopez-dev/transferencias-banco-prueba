package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;
import py.bancoprueba.banking.shared.framework.security.CurrentUser;
import py.bancoprueba.banking.transfers.application.usecases.ListRecentTransfersUseCase;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.ReverseTransferUseCase;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.request.ReversalRequest;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.response.OperatorTransferPageResponse;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.response.TransferResponse;

/** What the operator does with transfers (OPERADOR only, enforced in the security chain). Only translates HTTP. */
@RestController
@RequestMapping("/api/v1/operations")
class OperationsController {

	private final ListRecentTransfersUseCase listRecent;

	private final ReverseTransferUseCase reverseTransfer;

	OperationsController(ListRecentTransfersUseCase listRecent, ReverseTransferUseCase reverseTransfer) {
		this.listRecent = listRecent;
		this.reverseTransfer = reverseTransfer;
	}

	@GetMapping("/transfers")
	OperatorTransferPageResponse recent(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size) {
		return OperatorTransferPageResponse.from(listRecent.list(new PageRequest(page, size)));
	}

	/** The operator is the one in the token. The body is optional: no reason is also valid. */
	@PostMapping("/transfers/{id}/reversal")
	TransferResponse reverse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody(required = false) ReversalRequest request) {
		String reason = request == null ? null : request.reason();
		return TransferResponse.from(reverseTransfer.reverse(new ReverseTransferCommand(id, CurrentUser.username(jwt), reason)));
	}

}

package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import py.bancoprueba.banking.shared.framework.security.CurrentCustomer;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.exception.IdempotencyKeyMissingException;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.request.TransferRequest;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.response.TransferResponse;

/** Only translates HTTP to the use case and back: the rules live in the application hexagon. */
@RestController
@RequestMapping("/api/v1/transfers")
class TransferController {

	static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

	private final TransferMoneyUseCase transferMoney;

	TransferController(TransferMoneyUseCase transferMoney) {
		this.transferMoney = transferMoney;
	}

	@PostMapping
	ResponseEntity<TransferResponse> create(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader(value = IDEMPOTENCY_KEY_HEADER, required = false) String idempotencyKey,
			@Valid @RequestBody TransferRequest request) {
		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new IdempotencyKeyMissingException();
		}
		TransferResult result = transferMoney
			.transfer(request.toCommand(CurrentCustomer.id(jwt), IdempotencyKey.parse(idempotencyKey)));
		return switch (result) {
			case TransferResult.Completed completed -> ResponseEntity.status(HttpStatus.CREATED)
				.body(TransferResponse.from(completed.transfer(), completed.sourceMaskedNumber()));
			case TransferResult.Rejected rejected ->
				throw new TransferRejectedException(rejected.transfer().rejectionReason(), rejected.transfer().id());
			case TransferResult.KeyReused reused -> throw new IdempotencyKeyReusedException();
		};
	}

}

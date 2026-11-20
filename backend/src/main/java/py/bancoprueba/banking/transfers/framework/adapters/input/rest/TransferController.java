package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import py.bancoprueba.banking.accounts.domain.vo.PageRequest;

import py.bancoprueba.banking.shared.framework.security.CurrentCustomer;
import py.bancoprueba.banking.transfers.application.usecases.GetCustomerTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.ListCustomerTransfersUseCase;
import py.bancoprueba.banking.transfers.application.usecases.QuoteResult;
import py.bancoprueba.banking.transfers.application.usecases.QuoteTransferUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;
import py.bancoprueba.banking.transfers.domain.exception.IdempotencyKeyMissingException;
import py.bancoprueba.banking.transfers.domain.vo.IdempotencyKey;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.request.TransferQuoteRequest;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.request.TransferRequest;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.response.TransferPageResponse;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.response.TransferQuoteResponse;
import py.bancoprueba.banking.transfers.framework.adapters.input.rest.response.TransferResponse;

/** Only translates HTTP to the use case and back: the rules live in the application hexagon. */
@RestController
@RequestMapping("/api/v1/transfers")
class TransferController {

	static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

	private final TransferMoneyUseCase transferMoney;

	private final QuoteTransferUseCase quoteTransfer;

	private final ListCustomerTransfersUseCase listTransfers;

	private final GetCustomerTransferUseCase getTransfer;

	TransferController(TransferMoneyUseCase transferMoney, QuoteTransferUseCase quoteTransfer,
			ListCustomerTransfersUseCase listTransfers, GetCustomerTransferUseCase getTransfer) {
		this.transferMoney = transferMoney;
		this.quoteTransfer = quoteTransfer;
		this.listTransfers = listTransfers;
		this.getTransfer = getTransfer;
	}

	@GetMapping
	TransferPageResponse list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE) int size) {
		return TransferPageResponse.from(listTransfers.list(CurrentCustomer.id(jwt), new PageRequest(page, size)));
	}

	@GetMapping("/{id}")
	TransferResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return TransferResponse.from(getTransfer.get(CurrentCustomer.id(jwt), id));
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

	/** Read only: it writes nothing and needs no idempotency key. A rejection carries no transfer id. */
	@PostMapping("/quote")
	TransferQuoteResponse quote(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TransferQuoteRequest request) {
		return switch (quoteTransfer.quote(request.toCommand(CurrentCustomer.id(jwt)))) {
			case QuoteResult.Priced priced -> TransferQuoteResponse.from(priced);
			case QuoteResult.Refused refused -> throw new TransferRejectedException(refused.reason(), null);
		};
	}

}

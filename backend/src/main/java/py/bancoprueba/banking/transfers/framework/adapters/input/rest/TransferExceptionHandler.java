package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import java.util.List;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.servlet.http.HttpServletRequest;

import py.bancoprueba.banking.accounts.domain.exception.InvalidAccountNumberException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidMoneyException;
import py.bancoprueba.banking.shared.framework.web.Problems;
import py.bancoprueba.banking.transfers.domain.exception.IdempotencyKeyMissingException;
import py.bancoprueba.banking.transfers.domain.exception.InvalidIdempotencyKeyException;
import py.bancoprueba.banking.transfers.domain.exception.ReversalInsufficientFundsException;
import py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException;
import py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotFoundException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotReversibleException;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * problem+json of the transfers endpoints. It only applies to {@link TransferController} and {@link OperationsController}
 * and runs before the global
 * handler, which would otherwise turn these exceptions into a 500. The 422 carries the {@code code} (the rejection
 * reason) and, unless it is a quote (nothing recorded), the {@code transferId} of the RECHAZADA transfer.
 */
@RestControllerAdvice(assignableTypes = { TransferController.class, OperationsController.class })
@Order(Ordered.HIGHEST_PRECEDENCE)
class TransferExceptionHandler {

	private record Text(String title, String detail) {
	}

	@ExceptionHandler(TransferRejectedException.class)
	ResponseEntity<ProblemDetail> handleRejected(TransferRejectedException ex, HttpServletRequest request) {
		Text text = textOf(ex.reason());
		ProblemDetail problem = Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, ex.reason().name(), text.title(),
				text.detail(), request);
		if (ex.transferId() != null) {
			problem.setProperty("transferId", ex.transferId());
		}
		return respond(problem);
	}

	@ExceptionHandler(TransferNotFoundException.class)
	ResponseEntity<ProblemDetail> handleNotFound(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND", "Transferencia no encontrada",
				"No encontramos la transferencia.", request));
	}

	@ExceptionHandler(TransferAlreadyReversedException.class)
	ResponseEntity<ProblemDetail> handleAlreadyReversed(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.CONFLICT, "TRANSFER_ALREADY_REVERSED", "Transferencia ya reversada",
				"La transferencia ya estaba reversada.", request));
	}

	@ExceptionHandler(ReversalWindowExpiredException.class)
	ResponseEntity<ProblemDetail> handleWindowExpired(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "REVERSAL_WINDOW_EXPIRED",
				"Ventana de reversa vencida", "Pasaron más de 24 horas desde que se completó.", request));
	}

	@ExceptionHandler(TransferNotReversibleException.class)
	ResponseEntity<ProblemDetail> handleNotReversible(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "TRANSFER_NOT_REVERSIBLE",
				"Transferencia no reversible", "Solo se pueden reversar transferencias completadas.", request));
	}

	@ExceptionHandler(ReversalInsufficientFundsException.class)
	ResponseEntity<ProblemDetail> handleReversalWithoutFunds(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "REVERSAL_INSUFFICIENT_FUNDS",
				"Saldo insuficiente para la reversa", "La cuenta de destino no tiene saldo para devolver el dinero.",
				request));
	}

	@ExceptionHandler(IdempotencyKeyReusedException.class)
	ResponseEntity<ProblemDetail> handleKeyReused(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED",
				"Clave de idempotencia reutilizada", "La clave de idempotencia ya se usó con otros datos.", request));
	}

	@ExceptionHandler(IdempotencyKeyMissingException.class)
	ResponseEntity<ProblemDetail> handleKeyMissing(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_MISSING", "Falta la clave de idempotencia",
				"Falta la cabecera Idempotency-Key.", request));
	}

	@ExceptionHandler(InvalidIdempotencyKeyException.class)
	ResponseEntity<ProblemDetail> handleInvalidKey(HttpServletRequest request) {
		return invalid("Idempotency-Key", "Debe ser un UUID.", request);
	}

	@ExceptionHandler(InvalidMoneyException.class)
	ResponseEntity<ProblemDetail> handleInvalidMoney(HttpServletRequest request) {
		return invalid("amount", "Monto inválido para la moneda de la cuenta de origen.", request);
	}

	@ExceptionHandler(InvalidAccountNumberException.class)
	ResponseEntity<ProblemDetail> handleInvalidAccountNumber(HttpServletRequest request) {
		return invalid("destinationAccountNumber", "Debe tener entre 8 y 20 dígitos.", request);
	}

	private ResponseEntity<ProblemDetail> invalid(String field, String message, HttpServletRequest request) {
		return respond(Problems.invalidRequest(List.of(new Problems.FieldError(field, message)), request));
	}

	private static Text textOf(RejectionReason reason) {
		return switch (reason) {
			case INSUFFICIENT_FUNDS -> new Text("Saldo insuficiente", "Saldo insuficiente.");
			case DAILY_LIMIT_EXCEEDED -> new Text("Límite diario superado", "Superaste el límite diario.");
			case DESTINATION_NOT_FOUND ->
				new Text("Cuenta de destino inexistente", "La cuenta de destino no existe.");
			case DESTINATION_INACTIVE ->
				new Text("Cuenta de destino inactiva", "La cuenta de destino está inactiva.");
			case SAME_ACCOUNT -> new Text("Misma cuenta", "No podés transferir a la misma cuenta.");
			case CURRENCY_MISMATCH ->
				new Text("Moneda distinta", "La cuenta de destino tiene otra moneda.");
			case SOURCE_INACTIVE -> new Text("Cuenta de origen inactiva", "La cuenta de origen está inactiva.");
			case EXCHANGE_RATE_UNAVAILABLE ->
				new Text("Sin tipo de cambio", "No hay un tipo de cambio disponible. Probá más tarde.");
			case AMOUNT_TOO_SMALL -> new Text("Monto demasiado chico",
					"El monto es demasiado chico para convertirlo a la moneda del destino.");
		};
	}

	private ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
		return ResponseEntity.status(problem.getStatus())
			.contentType(MediaType.valueOf(Problems.MEDIA_TYPE))
			.body(problem);
	}

}

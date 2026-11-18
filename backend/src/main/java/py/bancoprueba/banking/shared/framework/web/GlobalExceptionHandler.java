package py.bancoprueba.banking.shared.framework.web;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import jakarta.servlet.http.HttpServletRequest;
import py.bancoprueba.banking.accounts.domain.exception.AccountNotFoundException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidDateRangeException;
import py.bancoprueba.banking.accounts.domain.exception.InvalidPageRequestException;
import py.bancoprueba.banking.authentication.domain.exception.InvalidCredentialsException;

/**
 * Turns every exception into {@code application/problem+json} without stack traces or internals.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ProblemDetail> handleBodyValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
		List<Problems.FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
			.map(e -> new Problems.FieldError(e.getField(), String.valueOf(e.getDefaultMessage())))
			.toList();
		return badRequest(errors, request);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ProblemDetail> handleMethodValidation(HandlerMethodValidationException ex,
			HttpServletRequest request) {
		List<Problems.FieldError> errors = ex.getParameterValidationResults().stream()
			.flatMap(result -> result.getResolvableErrors().stream()
				.map(e -> new Problems.FieldError(result.getMethodParameter().getParameterName(),
						String.valueOf(e.getDefaultMessage()))))
			.toList();
		return badRequest(errors, request);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ProblemDetail> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
		return badRequest(List.of(), request);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
			HttpServletRequest request) {
		return badRequest(List.of(new Problems.FieldError(ex.getName(), "Valor con formato inválido.")), request);
	}

	@ExceptionHandler(InvalidDateRangeException.class)
	ResponseEntity<ProblemDetail> handleInvalidDateRange(HttpServletRequest request) {
		return badRequest(List.of(new Problems.FieldError("from", "La fecha «desde» no puede ser posterior a «hasta».")),
				request);
	}

	@ExceptionHandler(InvalidPageRequestException.class)
	ResponseEntity<ProblemDetail> handleInvalidPageRequest(InvalidPageRequestException ex,
			HttpServletRequest request) {
		String message = "page".equals(ex.field()) ? "La página no puede ser negativa."
				: "El tamaño de página debe estar entre 1 y 100.";
		return badRequest(List.of(new Problems.FieldError(ex.field(), message)), request);
	}

	@ExceptionHandler(InvalidCredentialsException.class)
	ResponseEntity<ProblemDetail> handleInvalidCredentials(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Credenciales inválidas",
				"Usuario o contraseña inválidos.", request));
	}

	@ExceptionHandler(AccountNotFoundException.class)
	ResponseEntity<ProblemDetail> handleAccountNotFound(HttpServletRequest request) {
		return respond(Problems.of(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Cuenta no encontrada",
				"No encontramos la cuenta solicitada.", request));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) throws Exception {
		// Security exceptions belong to the Security handlers (401/403), not to a 500.
		if (ex instanceof AccessDeniedException || ex instanceof AuthenticationException) {
			throw ex;
		}
		// Framework exceptions that already carry their status (404, 405, 415...) keep it.
		if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
			HttpStatusCode status = errorResponse.getStatusCode();
			ProblemDetail problem = Problems.of(HttpStatus.valueOf(status.value()), "HTTP_" + status.value(),
					"Solicitud no procesable", "No se pudo procesar la solicitud.", request);
			return respond(problem);
		}
		log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
		ProblemDetail problem = Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Error interno",
				"Ocurrió un error inesperado. Intentá de nuevo más tarde.", request);
		return respond(problem);
	}

	private ResponseEntity<ProblemDetail> badRequest(List<Problems.FieldError> errors, HttpServletRequest request) {
		return respond(Problems.invalidRequest(errors, request));
	}

	private ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
		return ResponseEntity.status(problem.getStatus())
			.contentType(MediaType.valueOf(Problems.MEDIA_TYPE))
			.body(problem);
	}

}

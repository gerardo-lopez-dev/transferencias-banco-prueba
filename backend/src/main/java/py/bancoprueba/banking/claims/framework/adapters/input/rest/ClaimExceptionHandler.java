package py.bancoprueba.banking.claims.framework.adapters.input.rest;

import java.util.List;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.servlet.http.HttpServletRequest;

import py.bancoprueba.banking.claims.domain.exception.InvalidClaimTextException;
import py.bancoprueba.banking.shared.framework.web.Problems;

/**
 * problem+json of the claims endpoint. A text that passes the Bean Validation but not the domain (for example, one
 * made of spaces) is a 400 too.
 */
@RestControllerAdvice(assignableTypes = ClaimController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class ClaimExceptionHandler {

	@ExceptionHandler(InvalidClaimTextException.class)
	ResponseEntity<ProblemDetail> handleInvalidText(HttpServletRequest request) {
		ProblemDetail problem = Problems.invalidRequest(
				List.of(new Problems.FieldError("text", "Debe tener entre 10 y 2000 caracteres.")), request);
		return ResponseEntity.status(problem.getStatus()).contentType(MediaType.valueOf(Problems.MEDIA_TYPE)).body(problem);
	}

}

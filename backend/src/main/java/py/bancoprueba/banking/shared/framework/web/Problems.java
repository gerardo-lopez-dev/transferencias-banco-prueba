package py.bancoprueba.banking.shared.framework.web;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Builds the RFC 9457 bodies used by every error path (MVC advice and Security handlers),
 * so they all share the same shape: {@code code} and {@code correlationId} extensions.
 */
public final class Problems {

	public static final String MEDIA_TYPE = "application/problem+json";

	private Problems() {
	}

	public static ProblemDetail of(HttpStatus status, String code, String title, String detail,
			HttpServletRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setType(URI.create("urn:bancoprueba:problem:" + code.toLowerCase().replace('_', '-')));
		problem.setTitle(title);
		problem.setInstance(URI.create(request.getRequestURI()));
		problem.setProperty("code", code);
		problem.setProperty("correlationId", CorrelationId.current().orElse(null));
		return problem;
	}

	public static ProblemDetail invalidRequest(List<FieldError> errors, HttpServletRequest request) {
		ProblemDetail problem = of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Solicitud inválida",
				"La solicitud tiene datos inválidos.", request);
		if (!errors.isEmpty()) {
			problem.setProperty("errors", errors);
		}
		return problem;
	}

	public record FieldError(String field, String message) {
	}

}

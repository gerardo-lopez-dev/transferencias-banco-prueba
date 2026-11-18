package py.bancoprueba.banking.shared.framework.security;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.shared.framework.web.Problems;
import tools.jackson.databind.json.JsonMapper;

/**
 * 401 and 403 written by Security (outside MVC) in the same problem+json format as the advice.
 */
@Component
public class ProblemSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

	private static final Logger log = LoggerFactory.getLogger(ProblemSecurityHandlers.class);

	private final JsonMapper jsonMapper;

	private final RecordAuditEventUseCase audit;

	ProblemSecurityHandlers(JsonMapper jsonMapper, RecordAuditEventUseCase audit) {
		this.jsonMapper = jsonMapper;
		this.audit = audit;
	}

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException exception) throws IOException {
		write(response, Problems.of(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "No autenticado",
				"Necesitás iniciar sesión.", request));
	}

	@Override
	public void handle(HttpServletRequest request, HttpServletResponse response,
			AccessDeniedException exception) throws IOException {
		auditDenial(request);
		write(response, Problems.of(HttpStatus.FORBIDDEN, "FORBIDDEN", "Acceso denegado",
				"No tenés permiso para esta operación.", request));
	}

	/** A failure to audit must never change the 403 the client gets. */
	private void auditDenial(HttpServletRequest request) {
		try {
			String actor = null;
			String role = null;
			Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
			if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
				actor = jwtAuthentication.getToken().getClaimAsString(JwtClaims.USERNAME);
				role = jwtAuthentication.getToken().getClaimAsString(JwtClaims.ROLE);
			}
			audit.recordIndependently(AuditAction.ACCESS_DENIED, actor, role,
					request.getMethod() + " " + request.getRequestURI(), "DENIED");
		}
		catch (RuntimeException e) {
			log.error("Could not record the ACCESS_DENIED audit event", e);
		}
	}

	private void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("type", problem.getType().toString());
		body.put("title", problem.getTitle());
		body.put("status", problem.getStatus());
		body.put("detail", problem.getDetail());
		body.put("instance", problem.getInstance().toString());
		body.putAll(problem.getProperties());
		response.setStatus(problem.getStatus());
		response.setContentType(Problems.MEDIA_TYPE);
		response.setCharacterEncoding("UTF-8");
		response.getWriter().write(jsonMapper.writeValueAsString(body));
	}

}

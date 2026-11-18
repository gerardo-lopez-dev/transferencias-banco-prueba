package py.bancoprueba.banking.claims.framework.adapters.output.audit;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.claims.application.ports.output.ClaimAuditOutputPort;
import py.bancoprueba.banking.claims.application.usecases.ClassifiedClaim;
import py.bancoprueba.banking.shared.framework.security.JwtClaims;

/**
 * Records {@code CLAIM_CLASSIFIED} through the audit module's use case. The result is
 * {@code <SOURCE>:<CATEGORIA>:<PRIORIDAD>} (for example {@code RULES:FRAUDE:ALTA}); the claim text, original or
 * masked, is never part of the event.
 */
@Component
class ClaimAuditAdapter implements ClaimAuditOutputPort {

	private static final String ROLE = "CLIENTE";

	private static final String RESOURCE = "claim";

	private final RecordAuditEventUseCase audit;

	ClaimAuditAdapter(RecordAuditEventUseCase audit) {
		this.audit = audit;
	}

	@Override
	public void classified(ClassifiedClaim claim) {
		String result = claim.source() + ":" + claim.classification().categoria() + ":"
				+ claim.classification().prioridad();
		audit.record(AuditAction.CLAIM_CLASSIFIED, actor(), ROLE, RESOURCE, result);
	}

	private static String actor() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
			return jwtAuthentication.getToken().getClaimAsString(JwtClaims.USERNAME);
		}
		return null;
	}

}

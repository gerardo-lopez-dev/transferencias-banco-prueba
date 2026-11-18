package py.bancoprueba.banking.accounts.framework.adapters.output.audit;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.accounts.application.ports.output.AccountAccessAuditPort;
import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.shared.framework.security.JwtClaims;

/**
 * Records the access to a foreign account through the audit module's use case. Own transaction, so the
 * event stays even though the request ends in a 404. The resource is the opaque id, never the account number.
 */
@Component
class AccountAccessAuditAdapter implements AccountAccessAuditPort {

	private static final String ROLE = "CLIENTE";

	private final RecordAuditEventUseCase audit;

	AccountAccessAuditAdapter(RecordAuditEventUseCase audit) {
		this.audit = audit;
	}

	@Override
	public void foreignAccountAccess(UUID customerId, UUID accountId) {
		audit.recordIndependently(AuditAction.ACCOUNT_ACCESS_DENIED, actor(), ROLE, "account:" + accountId,
				"NOT_FOUND");
	}

	private static String actor() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
			return jwtAuthentication.getToken().getClaimAsString(JwtClaims.USERNAME);
		}
		return null;
	}

}

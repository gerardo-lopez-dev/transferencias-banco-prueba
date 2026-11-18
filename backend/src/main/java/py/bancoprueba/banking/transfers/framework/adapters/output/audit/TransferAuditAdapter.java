package py.bancoprueba.banking.transfers.framework.adapters.output.audit;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.audit.application.usecases.RecordAuditEventUseCase;
import py.bancoprueba.banking.audit.domain.vo.AuditAction;
import py.bancoprueba.banking.shared.framework.security.JwtClaims;
import py.bancoprueba.banking.transfers.application.ports.output.TransferAuditOutputPort;
import py.bancoprueba.banking.transfers.domain.entity.Transfer;

/**
 * Records the outcome of a transfer through the audit module's use case, with {@code record}: the event joins the
 * transaction of the transfer, so if the transfer rolls back, the event goes with it (D9). The resource is the
 * opaque transfer id: never an account number, an amount or the idempotency key.
 */
@Component
class TransferAuditAdapter implements TransferAuditOutputPort {

	private static final String ROLE = "CLIENTE";

	private static final String COMPLETED_RESULT = "COMPLETADA";

	private final RecordAuditEventUseCase audit;

	TransferAuditAdapter(RecordAuditEventUseCase audit) {
		this.audit = audit;
	}

	@Override
	public void completed(Transfer transfer) {
		audit.record(AuditAction.TRANSFER_COMPLETED, actor(), ROLE, resource(transfer), COMPLETED_RESULT);
	}

	@Override
	public void rejected(Transfer transfer) {
		audit.record(AuditAction.TRANSFER_REJECTED, actor(), ROLE, resource(transfer),
				transfer.rejectionReason().name());
	}

	private static String resource(Transfer transfer) {
		return "transfer:" + transfer.id();
	}

	private static String actor() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
			return jwtAuthentication.getToken().getClaimAsString(JwtClaims.USERNAME);
		}
		return null;
	}

}

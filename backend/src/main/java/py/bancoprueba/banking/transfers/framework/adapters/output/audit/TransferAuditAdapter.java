package py.bancoprueba.banking.transfers.framework.adapters.output.audit;

import java.util.UUID;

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

	private static final String OPERATOR_ROLE = "OPERADOR";

	private static final String COMPLETED_RESULT = "COMPLETADA";

	private static final String REVERSED_RESULT = "REVERSADA";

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

	@Override
	public void reversed(Transfer transfer) {
		audit.record(AuditAction.TRANSFER_REVERSED, actor(), OPERATOR_ROLE, resource(transfer.id()), REVERSED_RESULT);
	}

	@Override
	public void reversalRejected(UUID transferId, String resultCode) {
		audit.recordIndependently(AuditAction.REVERSAL_REJECTED, actor(), OPERATOR_ROLE, resource(transferId), resultCode);
	}

	@Override
	public void foreignAccess(UUID transferId) {
		audit.recordIndependently(AuditAction.TRANSFER_ACCESS_DENIED, actor(), ROLE, resource(transferId), "NOT_FOUND");
	}

	private static String resource(Transfer transfer) {
		return resource(transfer.id());
	}

	private static String resource(UUID transferId) {
		return "transfer:" + transferId;
	}

	private static String actor() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
			return jwtAuthentication.getToken().getClaimAsString(JwtClaims.USERNAME);
		}
		return null;
	}

}

package py.bancoprueba.banking.accounts.application.ports.output;

import java.util.UUID;

/** Outbound port: leaves a trace of suspicious access to accounts. The actor and the request data come from the adapter. */
public interface AccountAccessAuditPort {

	/** A customer asked for an account that is not theirs. */
	void foreignAccountAccess(UUID customerId, UUID accountId);

}

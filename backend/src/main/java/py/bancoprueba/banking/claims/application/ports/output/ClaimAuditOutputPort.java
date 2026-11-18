package py.bancoprueba.banking.claims.application.ports.output;

import py.bancoprueba.banking.claims.application.usecases.ClassifiedClaim;

/** Outbound port: leaves the audit trail of a classification. The text of the claim never goes in it. */
public interface ClaimAuditOutputPort {

	void classified(ClassifiedClaim claim);

}

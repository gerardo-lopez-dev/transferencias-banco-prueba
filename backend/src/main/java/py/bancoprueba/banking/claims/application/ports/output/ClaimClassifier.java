package py.bancoprueba.banking.claims.application.ports.output;

import py.bancoprueba.banking.claims.domain.exception.ClassificationFailedException;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;

/**
 * Outbound port (Strategy): classifies a claim. It receives a {@link MaskedClaimText}, never the original text, so no
 * implementation can leak personal data. Implementations: Claude, simulated and rules.
 */
public interface ClaimClassifier {

	/** @throws ClassificationFailedException if it cannot produce a valid classification */
	ClaimClassification classify(MaskedClaimText text);

	/** Who this classifier is, for the response header and the audit trail. */
	ClassificationSource source();

}

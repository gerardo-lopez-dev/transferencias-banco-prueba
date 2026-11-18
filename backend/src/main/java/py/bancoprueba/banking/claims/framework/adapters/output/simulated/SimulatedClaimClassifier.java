package py.bancoprueba.banking.claims.framework.adapters.output.simulated;

import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.framework.adapters.output.rules.RuleBasedClaimClassifier;

/**
 * Simulated mode (RF9): classifies with the keyword rules, with no network and no API key, and says so in the
 * source. It is deterministic: the same text always gives the same answer.
 */
public class SimulatedClaimClassifier implements ClaimClassifier {

	private final RuleBasedClaimClassifier rules;

	public SimulatedClaimClassifier(RuleBasedClaimClassifier rules) {
		this.rules = rules;
	}

	@Override
	public ClaimClassification classify(MaskedClaimText text) {
		return rules.classify(text);
	}

	@Override
	public ClassificationSource source() {
		return ClassificationSource.SIMULATED;
	}

}

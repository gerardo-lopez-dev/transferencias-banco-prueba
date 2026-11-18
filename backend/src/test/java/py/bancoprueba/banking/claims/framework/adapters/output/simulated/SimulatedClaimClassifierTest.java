package py.bancoprueba.banking.claims.framework.adapters.output.simulated;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.claims.domain.vo.Category;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClaimText;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.domain.vo.Priority;
import py.bancoprueba.banking.claims.domain.vo.SensitiveDataMasker;
import py.bancoprueba.banking.claims.framework.adapters.output.rules.RuleBasedClaimClassifier;

class SimulatedClaimClassifierTest {

	private final SimulatedClaimClassifier classifier = new SimulatedClaimClassifier(new RuleBasedClaimClassifier());

	@Test
	void isDeterministicAndSaysSimulated() {
		MaskedClaimText text = new SensitiveDataMasker().mask(new ClaimText("No reconozco un débito de mi tarjeta"));

		ClaimClassification first = classifier.classify(text);

		assertThat(first).isEqualTo(classifier.classify(text));
		assertThat(first.categoria()).isEqualTo(Category.FRAUDE);
		assertThat(first.prioridad()).isEqualTo(Priority.ALTA);
		assertThat(classifier.source()).isEqualTo(ClassificationSource.SIMULATED);
	}

}

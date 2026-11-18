package py.bancoprueba.banking.claims.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.claims.application.ports.output.ClaimAuditOutputPort;
import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.application.usecases.ClassifiedClaim;
import py.bancoprueba.banking.claims.domain.exception.ClassificationFailedException;
import py.bancoprueba.banking.claims.domain.exception.InvalidClaimClassificationException;
import py.bancoprueba.banking.claims.domain.vo.Category;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClaimText;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.domain.vo.Priority;
import py.bancoprueba.banking.claims.domain.vo.SensitiveDataMasker;
import py.bancoprueba.banking.claims.framework.adapters.output.rules.RuleBasedClaimClassifier;

/** The use case against fake ports: every failure of the primary classifier ends in RULES. */
class ClassifyClaimInputPortTest {

	private static final ClaimText FRAUD = new ClaimText("No reconozco un débito de mi tarjeta, creo que me la robaron");

	private final List<ClassifiedClaim> audited = new ArrayList<>();

	private final ClaimAuditOutputPort audit = audited::add;

	private final List<ClassificationSource> metrics = new ArrayList<>();

	private final List<String> received = new ArrayList<>();

	/** A primary classifier that records the text it receives and answers with {@code behavior}. */
	private ClaimClassifier primary(ClassificationSource source, Function<MaskedClaimText, ClaimClassification> behavior) {
		return new ClaimClassifier() {
			@Override
			public ClaimClassification classify(MaskedClaimText text) {
				received.add(text.value());
				return behavior.apply(text);
			}

			@Override
			public ClassificationSource source() {
				return source;
			}
		};
	}

	private ClassifyClaimInputPort useCase(ClaimClassifier primary) {
		return new ClassifyClaimInputPort(new SensitiveDataMasker(), primary, new RuleBasedClaimClassifier(), audit,
				metrics::add);
	}

	@Test
	void usesThePrimaryClassifierWhenItAnswers() {
		ClaimClassification answer = new ClaimClassification(Category.TARJETA, Priority.MEDIA, "Problema con la tarjeta.");

		ClassifiedClaim result = useCase(primary(ClassificationSource.LLM, text -> answer)).classify(FRAUD);

		assertThat(result.classification()).isEqualTo(answer);
		assertThat(result.source()).isEqualTo(ClassificationSource.LLM);
	}

	@Test
	void aSimulatedPrimaryKeepsItsSource() {
		ClassifiedClaim result = useCase(primary(ClassificationSource.SIMULATED, new RuleBasedClaimClassifier()::classify))
			.classify(FRAUD);

		assertThat(result.source()).isEqualTo(ClassificationSource.SIMULATED);
	}

	@Test
	void aFailureOfThePrimaryEndsInRules() {
		ClassifiedClaim result = useCase(primary(ClassificationSource.LLM, text -> {
			throw new ClassificationFailedException("timeout");
		})).classify(FRAUD);

		assertThat(result.source()).isEqualTo(ClassificationSource.RULES);
		assertThat(result.classification().categoria()).isEqualTo(Category.FRAUDE);
		assertThat(result.classification().prioridad()).isEqualTo(Priority.ALTA);
	}

	@Test
	void countsEachClassificationBySourceSoTheFallbackIsVisible() {
		useCase(primary(ClassificationSource.LLM, new RuleBasedClaimClassifier()::classify)).classify(FRAUD);
		useCase(primary(ClassificationSource.LLM, text -> {
			throw new ClassificationFailedException("timeout");
		})).classify(FRAUD);

		assertThat(metrics).containsExactly(ClassificationSource.LLM, ClassificationSource.RULES);
	}

	@Test
	void aClassificationThatBreaksTheSchemaEndsInRules() {
		ClassifiedClaim result = useCase(primary(ClassificationSource.LLM,
				text -> new ClaimClassification(Category.OTRO, Priority.BAJA, "a".repeat(250)))).classify(FRAUD);

		assertThat(result.source()).isEqualTo(ClassificationSource.RULES);
	}

	@Test
	void aValidationFailureOfThePrimaryEndsInRules() {
		ClassifiedClaim result = useCase(primary(ClassificationSource.LLM, text -> {
			throw new InvalidClaimClassificationException("bad");
		})).classify(FRAUD);

		assertThat(result.source()).isEqualTo(ClassificationSource.RULES);
	}

	@Test
	void aNullAnswerEndsInRules() {
		ClassifiedClaim result = useCase(primary(ClassificationSource.LLM, text -> null)).classify(FRAUD);

		assertThat(result.source()).isEqualTo(ClassificationSource.RULES);
	}

	@Test
	void theClassifierOnlyReceivesTheMaskedText() {
		ClaimText text = new ClaimText("Mi CI es 4.567.890, mi cuenta 1000001234, tarjeta 4111 1111 1111 1111, "
				+ "escribime a ana@mail.com o al 0981 123 456. No reconozco un débito.");

		useCase(primary(ClassificationSource.LLM, new RuleBasedClaimClassifier()::classify)).classify(text);

		assertThat(received).hasSize(1);
		assertThat(received.get(0)).doesNotContain("4.567.890", "1000001234", "4111 1111 1111 1111", "ana@mail.com",
				"0981 123 456")
			.contains("[DOCUMENTO]", "[CUENTA]", "[TARJETA]", "[CORREO]", "[TELEFONO]");
	}

	@Test
	void auditsEveryClassificationOnce() {
		useCase(primary(ClassificationSource.LLM, text -> {
			throw new ClassificationFailedException("timeout");
		})).classify(FRAUD);

		assertThat(audited).hasSize(1);
		assertThat(audited.get(0).source()).isEqualTo(ClassificationSource.RULES);
	}

}

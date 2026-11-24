package py.bancoprueba.banking.claims.framework.adapters.output.rules;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import py.bancoprueba.banking.claims.domain.vo.Category;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClaimText;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.domain.vo.Priority;
import py.bancoprueba.banking.claims.domain.vo.SensitiveDataMasker;

/** The fallback is explainable line by line: keywords to category, category to priority. */
class RuleBasedClaimClassifierTest {

	private final RuleBasedClaimClassifier classifier = new RuleBasedClaimClassifier();

	private final SensitiveDataMasker masker = new SensitiveDataMasker();

	private MaskedClaimText masked(String text) {
		return masker.mask(new ClaimText(text));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			No reconozco un débito de mi cuenta | FRAUDE | ALTA
			NO RECONOZCO ESE MOVIMIENTO | FRAUDE | ALTA
			Me robaron el celular y entraron al homebanking | FRAUDE | ALTA
			Creo que fue una estafa por teléfono | FRAUDE | ALTA
			Me llegó un correo de phishing y puse mi clave | FRAUDE | ALTA
			Hackearon mi usuario del banco | FRAUDE | ALTA
			No autoricé ese cobro | FRAUDE | ALTA
			Me debitaron de la cuenta sin autorización. Mi tarjeta es nueva | FRAUDE | ALTA
			Hicieron un pago con mi tarjeta SIN MI AUTORIZACIÓN | FRAUDE | ALTA
			Mi transferencia quedó sin autorizar | TRANSFERENCIA | MEDIA
			El cajero se quedó con mi tarjeta | TARJETA | MEDIA
			Mi tarjeta de débito no funciona en el comercio | TARJETA | MEDIA
			La transferencia de ayer no llegó al destinatario | TRANSFERENCIA | MEDIA
			Yo transferí y el dinero no llegó | TRANSFERENCIA | MEDIA
			Mi cuenta aparece bloqueada | CUENTA | BAJA
			No puedo ver mi saldo | CUENTA | BAJA
			Olvidé mi clave de acceso | CUENTA | BAJA
			Quiero saber el horario de atención | OTRO | BAJA
			Es urgente: necesito hablar con alguien del banco | OTRO | ALTA
			Me debitaron dos veces la transferencia | TRANSFERENCIA | ALTA
			Me debitaron la cuota otra vez | OTRO | ALTA
			Mi cuenta aparece bloqueada y es urgente | CUENTA | ALTA
			""")
	void classifiesByKeywords(String text, Category category, Priority priority) {
		ClaimClassification classification = classifier.classify(masked(text));

		assertThat(classification.categoria()).isEqualTo(category);
		assertThat(classification.prioridad()).isEqualTo(priority);
	}

	@Test
	void fraudWinsOverTheOtherCategories() {
		assertThat(classifier.classify(masked("Me robaron la tarjeta y vaciaron la cuenta con una transferencia")).categoria())
			.isEqualTo(Category.FRAUDE);
	}

	@Test
	void ignoresAccentsAndCase() {
		assertThat(classifier.classify(masked("TRANSFERI Y NO LLEGO")).categoria()).isEqualTo(Category.TRANSFERENCIA);
		assertThat(classifier.classify(masked("No me llegó la transferencia")).categoria()).isEqualTo(Category.TRANSFERENCIA);
	}

	@Test
	void matchesWordsFromTheirStartOnly() {
		// "problema" has no keyword at the start of a word, so it is not a "robo".
		assertThat(classifier.classify(masked("Tengo un problema con mi pedido")).categoria()).isEqualTo(Category.OTRO);
	}

	@Test
	void theSummaryIsTheFirstSentencesOfTheMaskedText() {
		ClaimClassification classification = classifier
			.classify(masked("No reconozco un débito de la cuenta 1000001234. Fue ayer. Quiero que lo revisen."));

		assertThat(classification.resumen())
			.isEqualTo("No reconozco un débito de la cuenta [CUENTA]. Fue ayer. Quiero que lo revisen.");
	}

	@Test
	void theSummaryNeverHoldsTheOriginalSensitiveData() {
		ClaimClassification classification = classifier.classify(masked("Mi CI es 4.567.890 y mi correo ana@mail.com"));

		assertThat(classification.resumen()).doesNotContain("4.567.890", "ana@mail.com").contains("[DOCUMENTO]", "[CORREO]");
	}

	@Test
	void theSummaryStopsAtTheLastSentenceThatFitsIn200Characters() {
		String first = "a".repeat(120) + ".";
		String second = "b".repeat(120) + ".";

		assertThat(classifier.classify(masked(first + " " + second)).resumen()).isEqualTo(first);
	}

	@Test
	void aSingleSentenceOver200CharactersIsCutAtAWordWithAnEllipsis() {
		String sentence = "palabra ".repeat(60).strip();

		String summary = classifier.classify(masked(sentence)).resumen();

		assertThat(summary).hasSizeLessThanOrEqualTo(200).endsWith("palabra…");
	}

	@Test
	void theSummaryCollapsesLineBreaksAndSpaces() {
		assertThat(classifier.classify(masked("Hola,\n\nno me llegó   la plata.")).resumen()).isEqualTo("Hola, no me llegó la plata.");
	}

	@Test
	void isDeterministicAndSaysRules() {
		MaskedClaimText text = masked("No reconozco un débito de mi tarjeta");

		assertThat(classifier.classify(text)).isEqualTo(classifier.classify(text));
		assertThat(classifier.source()).isEqualTo(ClassificationSource.RULES);
	}

}

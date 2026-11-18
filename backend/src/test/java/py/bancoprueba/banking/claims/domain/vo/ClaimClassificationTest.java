package py.bancoprueba.banking.claims.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.claims.domain.exception.ClassificationFailedException;
import py.bancoprueba.banking.claims.domain.exception.InvalidClaimClassificationException;

/** The schema validation of RF9 (b): validated, never fixed. */
class ClaimClassificationTest {

	@Test
	void acceptsAValidClassification() {
		ClaimClassification classification = new ClaimClassification(Category.FRAUDE, Priority.ALTA, "No reconoce un débito.");

		assertThat(classification.categoria()).isEqualTo(Category.FRAUDE);
		assertThat(classification.prioridad()).isEqualTo(Priority.ALTA);
	}

	@Test
	void acceptsASummaryOfExactly200Characters() {
		assertThat(new ClaimClassification(Category.OTRO, Priority.BAJA, "a".repeat(200)).resumen()).hasSize(200);
	}

	@Test
	void rejectsASummaryOver200CharactersWithoutCuttingIt() {
		assertThatThrownBy(() -> new ClaimClassification(Category.OTRO, Priority.BAJA, "a".repeat(201)))
			.isInstanceOf(InvalidClaimClassificationException.class);
	}

	@Test
	void rejectsMissingOrBlankFields() {
		assertThatThrownBy(() -> new ClaimClassification(null, Priority.BAJA, "ok")).isInstanceOf(ClassificationFailedException.class);
		assertThatThrownBy(() -> new ClaimClassification(Category.OTRO, null, "ok")).isInstanceOf(ClassificationFailedException.class);
		assertThatThrownBy(() -> new ClaimClassification(Category.OTRO, Priority.BAJA, null)).isInstanceOf(ClassificationFailedException.class);
		assertThatThrownBy(() -> new ClaimClassification(Category.OTRO, Priority.BAJA, "   ")).isInstanceOf(ClassificationFailedException.class);
	}

	@Test
	void rejectsControlCharactersInTheSummary() {
		assertThatThrownBy(() -> new ClaimClassification(Category.OTRO, Priority.BAJA, "línea 1\nlínea 2"))
			.isInstanceOf(InvalidClaimClassificationException.class);
		assertThatThrownBy(() -> new ClaimClassification(Category.OTRO, Priority.BAJA, "con\ttab"))
			.isInstanceOf(InvalidClaimClassificationException.class);
	}

	@Test
	void theEnumsHaveExactlyTheValuesOfTheExercise() {
		assertThat(Category.values()).extracting(Enum::name)
			.containsExactly("FRAUDE", "TRANSFERENCIA", "TARJETA", "CUENTA", "OTRO");
		assertThat(Priority.values()).extracting(Enum::name).containsExactly("ALTA", "MEDIA", "BAJA");
	}

}

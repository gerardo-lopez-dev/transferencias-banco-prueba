package py.bancoprueba.banking.claims.domain.vo;

import py.bancoprueba.banking.claims.domain.exception.InvalidClaimClassificationException;

/**
 * The result of classifying a claim (RF9). The constructor is the schema validation (b): category and priority are
 * present, and the summary is not blank, has no control characters and has at most 200 characters. A longer summary
 * is rejected, never cut: an answer is validated, not fixed.
 *
 * @param categoria the category (the name is fixed by the exercise)
 * @param prioridad the priority (the name is fixed by the exercise)
 * @param resumen   the summary, in Spanish
 */
public record ClaimClassification(Category categoria, Priority prioridad, String resumen) {

	public static final int SUMMARY_MAX_LENGTH = 200;

	public ClaimClassification {
		if (categoria == null) {
			throw new InvalidClaimClassificationException("The category is required.");
		}
		if (prioridad == null) {
			throw new InvalidClaimClassificationException("The priority is required.");
		}
		if (resumen == null || resumen.isBlank()) {
			throw new InvalidClaimClassificationException("The summary is required.");
		}
		if (resumen.length() > SUMMARY_MAX_LENGTH) {
			throw new InvalidClaimClassificationException(
					"The summary has more than " + SUMMARY_MAX_LENGTH + " characters.");
		}
		if (resumen.chars().anyMatch(Character::isISOControl)) {
			throw new InvalidClaimClassificationException("The summary has control characters.");
		}
	}

}

package py.bancoprueba.banking.claims.framework.adapters.input.rest.response;

import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;

/**
 * Exactly the three keys of RF9, with the names fixed by the exercise (the revision is automatic): no other field.
 * Who classified goes in the {@code X-Classifier-Source} header.
 */
public record ClaimClassificationResponse(String categoria, String prioridad, String resumen) {

	public static ClaimClassificationResponse from(ClaimClassification classification) {
		return new ClaimClassificationResponse(classification.categoria().name(), classification.prioridad().name(),
				classification.resumen());
	}

}

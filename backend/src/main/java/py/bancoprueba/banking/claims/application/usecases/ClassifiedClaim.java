package py.bancoprueba.banking.claims.application.usecases;

import java.util.Objects;

import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;

/**
 * The outcome of the use case.
 *
 * @param classification a valid classification
 * @param source         who produced it
 */
public record ClassifiedClaim(ClaimClassification classification, ClassificationSource source) {

	public ClassifiedClaim {
		Objects.requireNonNull(classification, "classification");
		Objects.requireNonNull(source, "source");
	}

}

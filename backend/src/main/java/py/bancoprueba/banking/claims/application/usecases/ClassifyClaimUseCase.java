package py.bancoprueba.banking.claims.application.usecases;

import py.bancoprueba.banking.claims.domain.vo.ClaimText;

/** Use case: classify the free text of a customer claim. It always answers: if the model fails, the rules do. */
public interface ClassifyClaimUseCase {

	ClassifiedClaim classify(ClaimText text);

}

package py.bancoprueba.banking.claims.framework.adapters.input.rest;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

import py.bancoprueba.banking.claims.application.usecases.ClassifiedClaim;
import py.bancoprueba.banking.claims.application.usecases.ClassifyClaimUseCase;
import py.bancoprueba.banking.claims.framework.adapters.input.rest.request.ClaimRequest;
import py.bancoprueba.banking.claims.framework.adapters.input.rest.response.ClaimClassificationResponse;

/** Only translates HTTP to the use case and back. The text of the claim is never logged here. */
@RestController
@RequestMapping("/api/v1/claims")
class ClaimController {

	static final String SOURCE_HEADER = "X-Classifier-Source";

	private final ClassifyClaimUseCase classifyClaim;

	ClaimController(ClassifyClaimUseCase classifyClaim) {
		this.classifyClaim = classifyClaim;
	}

	@PostMapping("/classify")
	ResponseEntity<ClaimClassificationResponse> classify(@Valid @RequestBody ClaimRequest request) {
		ClassifiedClaim result = classifyClaim.classify(request.toClaimText());
		return ResponseEntity.ok()
			.header(SOURCE_HEADER, result.source().name())
			.body(ClaimClassificationResponse.from(result.classification()));
	}

}

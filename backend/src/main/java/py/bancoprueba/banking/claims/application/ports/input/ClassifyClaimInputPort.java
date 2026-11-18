package py.bancoprueba.banking.claims.application.ports.input;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import py.bancoprueba.banking.claims.application.ports.output.ClaimAuditOutputPort;
import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.application.ports.output.ClaimMetricsOutputPort;
import py.bancoprueba.banking.claims.application.ports.output.FallbackClaimClassifier;
import py.bancoprueba.banking.claims.application.usecases.ClassifiedClaim;
import py.bancoprueba.banking.claims.application.usecases.ClassifyClaimUseCase;
import py.bancoprueba.banking.claims.domain.exception.ClassificationFailedException;
import py.bancoprueba.banking.claims.domain.vo.ClaimClassification;
import py.bancoprueba.banking.claims.domain.vo.ClaimText;
import py.bancoprueba.banking.claims.domain.vo.MaskedClaimText;
import py.bancoprueba.banking.claims.domain.vo.SensitiveDataMasker;

/**
 * Use case: mask, classify with the primary classifier, and fall back to the rules if it fails for any reason
 * (timeout, provider error, refusal, invalid answer, or a classification that breaks the schema).
 *
 * <p>It has no transaction on purpose: the call to the model can take seconds and must not hold a database
 * connection. The audit event opens its own. Nothing here logs the text, original or masked.
 */
@Service
public class ClassifyClaimInputPort implements ClassifyClaimUseCase {

	private static final Logger log = LoggerFactory.getLogger(ClassifyClaimInputPort.class);

	private final SensitiveDataMasker masker;

	private final ClaimClassifier primary;

	private final FallbackClaimClassifier fallback;

	private final ClaimAuditOutputPort audit;

	private final ClaimMetricsOutputPort metrics;

	public ClassifyClaimInputPort(SensitiveDataMasker masker, ClaimClassifier primary, FallbackClaimClassifier fallback,
			ClaimAuditOutputPort audit, ClaimMetricsOutputPort metrics) {
		this.masker = masker;
		this.primary = primary;
		this.fallback = fallback;
		this.audit = audit;
		this.metrics = metrics;
	}

	@Override
	public ClassifiedClaim classify(ClaimText text) {
		MaskedClaimText masked = masker.mask(text);
		ClassifiedClaim result;
		try {
			// The constructor of ClaimClassification validates the schema again, whatever the classifier is.
			ClaimClassification classification = primary.classify(masked);
			if (classification == null) {
				throw new ClassificationFailedException("The classifier returned nothing.");
			}
			result = new ClassifiedClaim(classification, primary.source());
		}
		catch (ClassificationFailedException failure) {
			log.warn("Claim classifier {} failed ({}): using the rules", primary.source(),
					failure.getClass().getSimpleName());
			result = new ClassifiedClaim(fallback.classify(masked), fallback.source());
		}
		audit.classified(result);
		metrics.classified(result.source());
		return result;
	}

}

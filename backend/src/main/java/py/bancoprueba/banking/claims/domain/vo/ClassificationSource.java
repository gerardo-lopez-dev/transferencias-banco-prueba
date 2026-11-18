package py.bancoprueba.banking.claims.domain.vo;

/** Who produced a classification. It travels in the {@code X-Classifier-Source} header and in the audit trail. */
public enum ClassificationSource {

	/** The language model. */
	LLM,

	/** Simulated mode: no network, no API key. */
	SIMULATED,

	/** The rule-based fallback. */
	RULES

}

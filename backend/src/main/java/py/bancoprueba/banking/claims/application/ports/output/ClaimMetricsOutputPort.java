package py.bancoprueba.banking.claims.application.ports.output;

import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;

/** Outbound port: counts how each claim was classified (LLM, SIMULATED or RULES), to see how often the fallback runs. */
public interface ClaimMetricsOutputPort {

	void classified(ClassificationSource source);

}

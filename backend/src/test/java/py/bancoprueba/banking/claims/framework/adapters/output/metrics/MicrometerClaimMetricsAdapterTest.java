package py.bancoprueba.banking.claims.framework.adapters.output.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;

/** The counter has one low-cardinality tag, the source: it shows how often the rules answer instead of the model. */
class MicrometerClaimMetricsAdapterTest {

	private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

	private final MicrometerClaimMetricsAdapter adapter = new MicrometerClaimMetricsAdapter(registry);

	@Test
	void countsEachSourceApart() {
		adapter.classified(ClassificationSource.LLM);
		adapter.classified(ClassificationSource.RULES);
		adapter.classified(ClassificationSource.RULES);

		assertThat(registry.get("banking.claims.classified").tag("source", "LLM").counter().count()).isEqualTo(1);
		assertThat(registry.get("banking.claims.classified").tag("source", "RULES").counter().count()).isEqualTo(2);
	}

}

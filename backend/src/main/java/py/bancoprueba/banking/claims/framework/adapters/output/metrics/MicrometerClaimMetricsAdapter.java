package py.bancoprueba.banking.claims.framework.adapters.output.metrics;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.MeterRegistry;
import py.bancoprueba.banking.claims.application.ports.output.ClaimMetricsOutputPort;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;

/** Counter {@code banking.claims.classified{source}}: the claim text never goes in a tag. */
@Component
class MicrometerClaimMetricsAdapter implements ClaimMetricsOutputPort {

	static final String CLASSIFIED = "banking.claims.classified";

	private final MeterRegistry registry;

	MicrometerClaimMetricsAdapter(MeterRegistry registry) {
		this.registry = registry;
	}

	@Override
	public void classified(ClassificationSource source) {
		registry.counter(CLASSIFIED, "source", source.name()).increment();
	}

}

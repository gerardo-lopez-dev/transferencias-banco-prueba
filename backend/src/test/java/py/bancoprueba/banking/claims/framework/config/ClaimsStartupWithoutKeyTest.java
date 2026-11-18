package py.bancoprueba.banking.claims.framework.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.claims.application.ports.output.ClaimClassifier;
import py.bancoprueba.banking.claims.domain.vo.ClassificationSource;
import py.bancoprueba.banking.claims.framework.adapters.output.simulated.SimulatedClaimClassifier;

/** The whole application starts in {@code llm} mode without {@code ANTHROPIC_API_KEY}, and classifies in simulated mode. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "banking.claims.mode=llm", "ANTHROPIC_API_KEY=" })
class ClaimsStartupWithoutKeyTest {

	@Autowired
	private ClaimClassifier primary;

	@Test
	void startsAndTheSimulatedClassifierIsThePrimaryOne() {
		assertThat(primary).isInstanceOf(SimulatedClaimClassifier.class);
		assertThat(primary.source()).isEqualTo(ClassificationSource.SIMULATED);
	}

}

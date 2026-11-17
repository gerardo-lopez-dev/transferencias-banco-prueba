package py.bancoprueba.banking.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OpenApiContractFileTest {

	@Test
	void contractLoadsWithoutErrors() {
		assertThat(ContractAssertions.validator()).isNotNull();
	}

}

package py.bancoprueba.banking.accounts.application.ports.input;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PostTransferInputPortTest {

	@Test
	void withoutCustomerDescriptionOnlyTheFixedTextRemains() {
		assertThat(PostTransferInputPort.describe("Transferencia a ****4321", null)).isEqualTo("Transferencia a ****4321");
		assertThat(PostTransferInputPort.describe("Transferencia a ****4321", "   ")).isEqualTo("Transferencia a ****4321");
	}

	@Test
	void customerDescriptionIsAppendedAfterASeparator() {
		assertThat(PostTransferInputPort.describe("Transferencia de ****1234", " Alquiler "))
			.isEqualTo("Transferencia de ****1234 · Alquiler");
	}

	@Test
	void theResultNeverExceedsTheColumn() {
		String result = PostTransferInputPort.describe("Transferencia a ****4321", "x".repeat(140));
		assertThat(result).hasSize(140).startsWith("Transferencia a ****4321 · xxx");
	}

	@Test
	void aCutNeverSplitsASurrogatePair() {
		// "Transferencia a ****4321 · " has 27 chars; 112 'x' leave one slot, where the pair would be cut in half.
		String result = PostTransferInputPort.describe("Transferencia a ****4321", "x".repeat(112) + "😀");
		assertThat(result).hasSize(139);
		assertThat(Character.isHighSurrogate(result.charAt(result.length() - 1))).isFalse();
	}

}

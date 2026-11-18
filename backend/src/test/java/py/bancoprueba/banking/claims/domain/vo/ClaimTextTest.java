package py.bancoprueba.banking.claims.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.claims.domain.exception.InvalidClaimTextException;

class ClaimTextTest {

	@Test
	void keepsTheTrimmedText() {
		assertThat(new ClaimText("   no me llegó el dinero   ").value()).isEqualTo("no me llegó el dinero");
	}

	@Test
	void acceptsTheLimits() {
		assertThat(new ClaimText("a".repeat(10)).value()).hasSize(10);
		assertThat(new ClaimText("a".repeat(2000)).value()).hasSize(2000);
	}

	@Test
	void rejectsNullShortLongAndBlankTexts() {
		assertThatThrownBy(() -> new ClaimText(null)).isInstanceOf(InvalidClaimTextException.class);
		assertThatThrownBy(() -> new ClaimText("a".repeat(9))).isInstanceOf(InvalidClaimTextException.class);
		assertThatThrownBy(() -> new ClaimText("a".repeat(2001))).isInstanceOf(InvalidClaimTextException.class);
		assertThatThrownBy(() -> new ClaimText(" ".repeat(50))).isInstanceOf(InvalidClaimTextException.class);
		assertThatThrownBy(() -> new ClaimText("  corto  ")).isInstanceOf(InvalidClaimTextException.class);
	}

	@Test
	void toStringDoesNotPrintTheText() {
		assertThat(new ClaimText("mi cédula es 4567890")).hasToString("ClaimText[length=20]");
	}

}

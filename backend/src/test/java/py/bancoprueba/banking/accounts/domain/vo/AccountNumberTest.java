package py.bancoprueba.banking.accounts.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.exception.InvalidAccountNumberException;

class AccountNumberTest {

	@Test
	void masksAllButTheLastFourDigits() {
		assertThat(new AccountNumber("1000001234").masked()).isEqualTo("****1234");
	}

	@Test
	void toStringIsMaskedSoALogNeverShowsTheFullNumber() {
		AccountNumber number = new AccountNumber("1000001234");
		assertThat(number.toString()).isEqualTo("****1234").doesNotContain("1000001234");
		assertThat(("number=" + number)).doesNotContain("1000001234");
	}

	@Test
	void acceptsEightToTwentyDigits() {
		assertThat(new AccountNumber("12345678").value()).isEqualTo("12345678");
		assertThat(new AccountNumber("12345678901234567890").value()).hasSize(20);
	}

	@Test
	void rejectsTooShortTooLongAndNonDigits() {
		assertThatThrownBy(() -> new AccountNumber("1234567")).isInstanceOf(InvalidAccountNumberException.class);
		assertThatThrownBy(() -> new AccountNumber("123456789012345678901")).isInstanceOf(InvalidAccountNumberException.class);
		assertThatThrownBy(() -> new AccountNumber("1234abcd")).isInstanceOf(InvalidAccountNumberException.class);
		assertThatThrownBy(() -> new AccountNumber("1234 5678")).isInstanceOf(InvalidAccountNumberException.class);
	}

	@Test
	void exceptionMessageDoesNotContainTheValue() {
		assertThatThrownBy(() -> new AccountNumber("secret99")).hasMessageNotContaining("secret99");
	}

}

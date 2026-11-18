package py.bancoprueba.banking.claims.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Every format the masker promises (D2), and what it must leave alone. Plain unit tests, no Spring. */
class SensitiveDataMaskerTest {

	private final SensitiveDataMasker masker = new SensitiveDataMasker();

	private String mask(String text) {
		return masker.mask(new ClaimText(text)).value();
	}

	@ParameterizedTest
	@ValueSource(strings = { "4.567.890", "4567890", "12.345.678", "1234567", "12345", "12.345" })
	void masksAnIdentityDocumentWithOrWithoutDots(String document) {
		assertThat(mask("Mi documento es " + document + " y no puedo entrar"))
			.isEqualTo("Mi documento es [DOCUMENTO] y no puedo entrar");
	}

	@ParameterizedTest
	@ValueSource(strings = { "CI 4.567.890", "C.I. 4.567.890", "C.I.: 4567890", "CI Nº 4567890", "cédula 4.567.890",
			"Cédula de identidad: 4.567.890", "cedula 4567890", "CI es 4.567.890", "ci 123" })
	void masksTheNumberAfterAnIdentityPrefix(String text) {
		String masked = mask("Soy cliente, " + text + ", y necesito ayuda");
		assertThat(masked).contains("[DOCUMENTO]").doesNotContainPattern("\\d");
	}

	@ParameterizedTest
	@ValueSource(strings = { "1000001234", "12345678", "123456789012", "12345678901234567890" })
	void masksAnAccountNumberOfEightToTwentyDigits(String account) {
		assertThat(mask("Mi cuenta " + account + " tiene un problema")).isEqualTo("Mi cuenta [CUENTA] tiene un problema");
	}

	@ParameterizedTest
	@ValueSource(strings = { "4111111111111111", "4111 1111 1111 1111", "4111-1111-1111-1111", "3782 822463 10005",
			"4111 1111 1111 1" })
	void masksACardNumberOfThirteenToNineteenDigits(String card) {
		assertThat(mask("Me clonaron la tarjeta " + card + " ayer")).isEqualTo("Me clonaron la tarjeta [TARJETA] ayer");
	}

	@ParameterizedTest
	@ValueSource(strings = { "ana@mail.com", "ana.perez+banco@correo.com.py", "A_B-c@sub.dominio.org" })
	void masksAnEmail(String email) {
		assertThat(mask("Escribime a " + email + " por favor")).isEqualTo("Escribime a [CORREO] por favor");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0981 123 456", "0981123456", "0981-123-456", "0981.123.456", "+595 981 123456",
			"+595981123456", "+595 981 123 456", "+595-981-123-456" })
	void masksAParaguayanMobilePhone(String phone) {
		assertThat(mask("Llamame al " + phone + " cuando puedas")).isEqualTo("Llamame al [TELEFONO] cuando puedas");
	}

	@Test
	void masksEveryKindOfDataInTheSameText() {
		String masked = mask("Mi CI es 4.567.890, mi cuenta 1000001234, tarjeta 4111 1111 1111 1111, "
				+ "escribime a ana@mail.com o al 0981 123 456");

		assertThat(masked).isEqualTo("Mi CI es [DOCUMENTO], mi cuenta [CUENTA], tarjeta [TARJETA], "
				+ "escribime a [CORREO] o al [TELEFONO]");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			me debitaron Gs 1.500.000 hoy | me debitaron Gs 1.500.000 hoy
			me debitaron Gs. 1.500.000 hoy | me debitaron Gs. 1.500.000 hoy
			me debitaron PYG 1500000 hoy | me debitaron PYG 1500000 hoy
			me cobraron USD 250.00 de más | me cobraron USD 250.00 de más
			me cobraron USD 1.250,50 de más | me cobraron USD 1.250,50 de más
			me cobraron $ 250.000 de más | me cobraron $ 250.000 de más
			me cobraron 1.500.000 guaraníes | me cobraron 1.500.000 guaraníes
			me cobraron 250 dólares de más | me cobraron 250 dólares de más
			pasó el 18/11/2026 | pasó el 18/11/2026
			pasó el 18-11-2026 a las 10 | pasó el 18-11-2026 a las 10
			pasó el 2026-11-18 | pasó el 2026-11-18
			pasó a las 14:30 | pasó a las 14:30
			pasó a las 14:30:15 | pasó a las 14:30:15
			""")
	void leavesAmountsWithCurrencyDatesAndTimesAlone(String text, String expected) {
		assertThat(mask(text)).isEqualTo(expected);
	}

	@Test
	void maskedTextKeepsTheAmountAndTheDateNextToMaskedData() {
		String masked = mask("me debitaron Gs 1.500.000 el 18/11/2026 de mi cuenta 1000001234");

		assertThat(masked).isEqualTo("me debitaron Gs 1.500.000 el 18/11/2026 de mi cuenta [CUENTA]");
	}

	@Test
	void aTextWithoutSensitiveDataStaysTheSame() {
		assertThat(mask("No me llegó la transferencia de ayer")).isEqualTo("No me llegó la transferencia de ayer");
	}

	@Test
	void theMaskedTextAndTheClaimTextDoNotPrintTheirContent() {
		ClaimText text = new ClaimText("Mi cuenta 1000001234 tiene un problema");

		assertThat(text.toString()).doesNotContain("1000001234");
		assertThat(masker.mask(text).toString()).doesNotContain("cuenta");
	}

}

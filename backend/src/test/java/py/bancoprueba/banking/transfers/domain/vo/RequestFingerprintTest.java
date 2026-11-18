package py.bancoprueba.banking.transfers.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.exception.InvalidIdempotencyKeyException;

class RequestFingerprintTest {

	private static final UUID SOURCE = UUID.fromString("cccccccc-0000-0000-0000-000000000001");

	private static Money pyg(String amount) {
		return new Money(new BigDecimal(amount), Currency.PYG);
	}

	@Test
	void isASha256InHex() {
		assertThat(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000"), "Alquiler").value())
			.matches("^[0-9a-f]{64}$");
	}

	@Test
	void sameRequestSameFingerprint() {
		assertThat(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000"), "Alquiler"))
			.isEqualTo(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000"), "Alquiler"));
	}

	@Test
	void theAmountIsNormalizedToTheScaleOfTheCurrency() {
		assertThat(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000"), null))
			.isEqualTo(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000.00"), null));
		Money usdA = new Money(new BigDecimal("10"), Currency.USD);
		Money usdB = new Money(new BigDecimal("10.00"), Currency.USD);
		assertThat(RequestFingerprint.of(SOURCE, "2000004321", usdA, null))
			.isEqualTo(RequestFingerprint.of(SOURCE, "2000004321", usdB, null));
	}

	@Test
	void anAbsentDescriptionEqualsAnEmptyOne() {
		assertThat(RequestFingerprint.of(SOURCE, "2000004321", pyg("10"), null))
			.isEqualTo(RequestFingerprint.of(SOURCE, "2000004321", pyg("10"), ""));
	}

	@Test
	void anyChangedFieldChangesTheFingerprint() {
		RequestFingerprint base = RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000"), "Alquiler");

		assertThat(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500001"), "Alquiler")).isNotEqualTo(base);
		assertThat(RequestFingerprint.of(SOURCE, "2000004321", pyg("1500000"), "Otra")).isNotEqualTo(base);
		assertThat(RequestFingerprint.of(SOURCE, "2000004322", pyg("1500000"), "Alquiler")).isNotEqualTo(base);
		assertThat(RequestFingerprint.of(UUID.randomUUID(), "2000004321", pyg("1500000"), "Alquiler"))
			.isNotEqualTo(base);
	}

	@Test
	void theFieldSeparatorCannotBeFaked() {
		// Moving text across the separator must not give the same canonical string.
		assertThat(RequestFingerprint.of(SOURCE, "20000043", pyg("21"), "x"))
			.isNotEqualTo(RequestFingerprint.of(SOURCE, "200000432", pyg("1"), "x"));
	}

	@Test
	void rejectsAValueThatIsNotAHash() {
		assertThatThrownBy(() -> new RequestFingerprint("abc")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void idempotencyKeyParsesAUuidAndHidesItselfInLogs() {
		UUID uuid = UUID.randomUUID();
		IdempotencyKey key = IdempotencyKey.parse(uuid.toString());

		assertThat(key.value()).isEqualTo(uuid);
		assertThat(key.toString()).doesNotContain(uuid.toString());
		assertThatThrownBy(() -> IdempotencyKey.parse("not-a-uuid")).isInstanceOf(InvalidIdempotencyKeyException.class);
		assertThatThrownBy(() -> IdempotencyKey.parse("")).isInstanceOf(InvalidIdempotencyKeyException.class);
	}

}

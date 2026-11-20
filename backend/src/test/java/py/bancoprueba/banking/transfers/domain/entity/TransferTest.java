package py.bancoprueba.banking.transfers.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferException;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferTransitionException;
import py.bancoprueba.banking.transfers.domain.vo.Conversion;
import py.bancoprueba.banking.transfers.domain.vo.ExchangeRate;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

class TransferTest {

	private static final Instant CREATED = Instant.parse("2026-11-18T10:00:00Z");

	private static final Instant DONE = Instant.parse("2026-11-18T10:00:01Z");

	private static Transfer pending() {
		return Transfer.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "4321",
				new Money(new BigDecimal("1500000"), Currency.PYG), "Alquiler", CREATED);
	}

	@Test
	void bornPending() {
		Transfer transfer = pending();

		assertThat(transfer.status()).isEqualTo(TransferStatus.PENDIENTE);
		assertThat(transfer.rejectionReason()).isNull();
		assertThat(transfer.completedAt()).isNull();
	}

	@Test
	void pendingCompletes() {
		Transfer original = pending();

		Transfer completed = original.complete(DONE);

		assertThat(completed.status()).isEqualTo(TransferStatus.COMPLETADA);
		assertThat(completed.completedAt()).isEqualTo(DONE);
		assertThat(completed.rejectionReason()).isNull();
		assertThat(completed.id()).isEqualTo(original.id());
		assertThat(original.status()).isEqualTo(TransferStatus.PENDIENTE);
	}

	@Test
	void pendingIsRejectedWithItsReason() {
		Transfer rejected = pending().reject(RejectionReason.INSUFFICIENT_FUNDS);

		assertThat(rejected.status()).isEqualTo(TransferStatus.RECHAZADA);
		assertThat(rejected.rejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_FUNDS);
		assertThat(rejected.completedAt()).isNull();
	}

	@Test
	void aTransferThatIsNotPendingCannotMoveAgain() {
		Transfer completed = pending().complete(DONE);
		Transfer rejected = pending().reject(RejectionReason.SAME_ACCOUNT);

		assertThatThrownBy(() -> completed.complete(DONE)).isInstanceOf(InvalidTransferTransitionException.class);
		assertThatThrownBy(() -> completed.reject(RejectionReason.INSUFFICIENT_FUNDS))
			.isInstanceOf(InvalidTransferTransitionException.class);
		assertThatThrownBy(() -> rejected.complete(DONE)).isInstanceOf(InvalidTransferTransitionException.class);
		assertThatThrownBy(() -> rejected.reject(RejectionReason.SAME_ACCOUNT))
			.isInstanceOf(InvalidTransferTransitionException.class);
	}

	@Test
	void theReasonExistsOnlyInRejectedTransfers() {
		Transfer base = pending();

		assertThatThrownBy(() -> withStatus(base, TransferStatus.RECHAZADA, null, null))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> withStatus(base, TransferStatus.PENDIENTE, RejectionReason.SAME_ACCOUNT, null))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> withStatus(base, TransferStatus.COMPLETADA, RejectionReason.SAME_ACCOUNT, DONE))
			.isInstanceOf(InvalidTransferException.class);
	}

	@Test
	void completionDateExistsOnlyInCompletedTransfers() {
		Transfer base = pending();

		assertThatThrownBy(() -> withStatus(base, TransferStatus.COMPLETADA, null, null))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> withStatus(base, TransferStatus.PENDIENTE, null, DONE))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> withStatus(base, TransferStatus.RECHAZADA, RejectionReason.SAME_ACCOUNT, DONE))
			.isInstanceOf(InvalidTransferException.class);
		// A reversed transfer keeps the date it was completed (RFC-006): see TransferReverseTest.
		assertThatThrownBy(() -> withStatus(base, TransferStatus.REVERSADA, null, null))
			.isInstanceOf(InvalidTransferException.class);
	}

	@Test
	void everyRejectionReasonIsAccepted() {
		for (RejectionReason reason : RejectionReason.values()) {
			assertThat(pending().reject(reason).rejectionReason()).isEqualTo(reason);
		}
		assertThat(RejectionReason.values()).hasSize(9);
	}

	@Test
	void theDestinationMayBeUnknownWhenItDoesNotExist() {
		Transfer transfer = Transfer.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, "9999",
				new Money(BigDecimal.TEN, Currency.PYG), null, CREATED);

		assertThat(transfer.reject(RejectionReason.DESTINATION_NOT_FOUND).destinationAccountId()).isNull();
	}

	@Test
	void invalidDataIsRefused() {
		assertThatThrownBy(() -> Transfer.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, "12",
				new Money(BigDecimal.TEN, Currency.PYG), null, CREATED)).isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> Transfer.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, "1234",
				new Money(BigDecimal.ZERO, Currency.PYG), null, CREATED)).isInstanceOf(InvalidTransferException.class);
	}

	private static final ExchangeRate RATE = new ExchangeRate(UUID.randomUUID(), new BigDecimal("7300"),
			new BigDecimal("7400"), CREATED);

	private static Conversion conversion() {
		return RATE.convert(new Money(new BigDecimal("1500000"), Currency.PYG), Currency.USD);
	}

	private static Transfer withConversion(Transfer base, TransferStatus status, Instant completedAt, Conversion conversion) {
		return new Transfer(base.id(), base.customerId(), base.sourceAccountId(), base.destinationAccountId(),
				base.destinationLast4(), base.amount(), base.description(), status, null, base.createdAt(), completedAt,
				null, null, null, conversion);
	}

	@Test
	void completesWithAConversion() {
		Conversion conversion = conversion();

		Transfer completed = pending().complete(DONE, conversion);

		assertThat(completed.status()).isEqualTo(TransferStatus.COMPLETADA);
		assertThat(completed.conversion()).isEqualTo(conversion);
		assertThat(completed.credited()).isEqualTo(new Money(new BigDecimal("202.70"), Currency.USD));
	}

	@Test
	void reverseKeepsTheConversion() {
		Conversion conversion = conversion();

		Transfer reversed = pending().complete(DONE, conversion)
			.reverse(DONE, "operador1", null, java.time.Duration.ofHours(24));

		assertThat(reversed.conversion()).isEqualTo(conversion);
		assertThat(reversed.credited()).isEqualTo(conversion.credited());
	}

	@Test
	void creditedIsTheAmountWhenThereIsNoConversion() {
		Transfer completed = pending().complete(DONE);

		assertThat(completed.conversion()).isNull();
		assertThat(completed.credited()).isEqualTo(completed.amount());
	}

	@Test
	void aConversionOnlyExistsInCompletedOrReversedTransfers() {
		Transfer base = pending();

		assertThatThrownBy(() -> withConversion(base, TransferStatus.PENDIENTE, null, conversion()))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> new Transfer(base.id(), base.customerId(), base.sourceAccountId(),
				base.destinationAccountId(), base.destinationLast4(), base.amount(), base.description(),
				TransferStatus.RECHAZADA, RejectionReason.INSUFFICIENT_FUNDS, base.createdAt(), null, null, null, null,
				conversion())).isInstanceOf(InvalidTransferException.class);
	}

	@Test
	void aConversionMustBeInAnotherCurrencyAndAboveZero() {
		Transfer base = pending();
		Conversion sameCurrency = new Conversion(UUID.randomUUID(), new BigDecimal("1"),
				py.bancoprueba.banking.transfers.domain.vo.RateSide.BUY, new Money(BigDecimal.TEN, Currency.PYG));
		Conversion zero = RATE.convert(new Money(BigDecimal.ONE, Currency.PYG), Currency.USD);

		assertThatThrownBy(() -> withConversion(base, TransferStatus.COMPLETADA, DONE, sameCurrency))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> withConversion(base, TransferStatus.COMPLETADA, DONE, zero))
			.isInstanceOf(InvalidTransferException.class);
	}

	private static Transfer withStatus(Transfer base, TransferStatus status, RejectionReason reason, Instant completedAt) {
		return new Transfer(base.id(), base.customerId(), base.sourceAccountId(), base.destinationAccountId(),
				base.destinationLast4(), base.amount(), base.description(), status, reason, base.createdAt(), completedAt, null, null, null, null);
	}

}

package py.bancoprueba.banking.transfers.domain.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.domain.exception.InvalidTransferException;
import py.bancoprueba.banking.transfers.domain.exception.ReversalWindowExpiredException;
import py.bancoprueba.banking.transfers.domain.exception.TransferAlreadyReversedException;
import py.bancoprueba.banking.transfers.domain.exception.TransferNotReversibleException;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;
import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/** The reversal rules of D3: from which state, and the inclusive 24-hour window. Plain Java, no Spring. */
class TransferReverseTest {

	private static final Duration WINDOW = Duration.ofHours(24);

	private static final Instant CREATED = Instant.parse("2026-11-18T10:00:00Z");

	private static final Instant COMPLETED = Instant.parse("2026-11-18T10:00:01Z");

	private static Transfer pending() {
		return Transfer.pending(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "4321",
				new Money(new BigDecimal("1500000"), Currency.PYG), "Alquiler", CREATED);
	}

	private static Transfer completed() {
		return pending().complete(COMPLETED);
	}

	@Test
	void aCompletedTransferIsReversedAndKeepsItsCompletionDate() {
		Transfer completed = completed();
		Instant now = COMPLETED.plus(Duration.ofHours(2));

		Transfer reversed = completed.reverse(now, "operador1", "Error del cliente", WINDOW);

		assertThat(reversed.status()).isEqualTo(TransferStatus.REVERSADA);
		assertThat(reversed.reversedAt()).isEqualTo(now);
		assertThat(reversed.reversedBy()).isEqualTo("operador1");
		assertThat(reversed.reversalReason()).isEqualTo("Error del cliente");
		assertThat(reversed.completedAt()).isEqualTo(COMPLETED);
		assertThat(reversed.id()).isEqualTo(completed.id());
		assertThat(reversed.amount()).isEqualTo(completed.amount());
		assertThat(completed.status()).isEqualTo(TransferStatus.COMPLETADA);
	}

	@Test
	void theReasonIsOptionalAndBlankBecomesNull() {
		assertThat(completed().reverse(COMPLETED, "operador1", null, WINDOW).reversalReason()).isNull();
		assertThat(completed().reverse(COMPLETED, "operador1", "   ", WINDOW).reversalReason()).isNull();
		assertThat(completed().reverse(COMPLETED, "operador1", "  motivo  ", WINDOW).reversalReason()).isEqualTo("motivo");
	}

	@Test
	void exactlyAtTheEndOfTheWindowItIsStillAllowed() {
		Transfer reversed = completed().reverse(COMPLETED.plus(WINDOW), "operador1", null, WINDOW);

		assertThat(reversed.status()).isEqualTo(TransferStatus.REVERSADA);
	}

	@Test
	void oneSecondAfterTheWindowItIsRefused() {
		Transfer completed = completed();

		assertThatThrownBy(() -> completed.reverse(COMPLETED.plus(WINDOW).plusSeconds(1), "operador1", null, WINDOW))
			.isInstanceOf(ReversalWindowExpiredException.class);
		assertThatThrownBy(() -> completed.reverse(COMPLETED.plus(WINDOW).plusMillis(1), "operador1", null, WINDOW))
			.isInstanceOf(ReversalWindowExpiredException.class);
	}

	@Test
	void isReversibleAtFollowsTheSameInclusiveWindow() {
		Transfer completed = completed();

		assertThat(completed.isReversibleAt(COMPLETED.plus(WINDOW), WINDOW)).isTrue();
		assertThat(completed.isReversibleAt(COMPLETED.plus(WINDOW).plusSeconds(1), WINDOW)).isFalse();
		assertThat(pending().isReversibleAt(COMPLETED, WINDOW)).isFalse();
		assertThat(pending().reject(RejectionReason.SAME_ACCOUNT).isReversibleAt(COMPLETED, WINDOW)).isFalse();
		assertThat(completed.reverse(COMPLETED, "operador1", null, WINDOW).isReversibleAt(COMPLETED, WINDOW)).isFalse();
	}

	@Test
	void anAlreadyReversedTransferIsAConflict() {
		Transfer reversed = completed().reverse(COMPLETED, "operador1", null, WINDOW);

		assertThatThrownBy(() -> reversed.reverse(COMPLETED, "operador2", null, WINDOW))
			.isInstanceOf(TransferAlreadyReversedException.class);
	}

	@Test
	void aPendingOrRejectedTransferIsNotReversible() {
		assertThatThrownBy(() -> pending().reverse(COMPLETED, "operador1", null, WINDOW))
			.isInstanceOf(TransferNotReversibleException.class);
		assertThatThrownBy(() -> pending().reject(RejectionReason.INSUFFICIENT_FUNDS).reverse(COMPLETED, "operador1", null, WINDOW))
			.isInstanceOf(TransferNotReversibleException.class);
	}

	@Test
	void theOperatorIsRequired() {
		Transfer completed = completed();

		assertThatThrownBy(() -> completed.reverse(COMPLETED, null, null, WINDOW)).isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> completed.reverse(COMPLETED, " ", null, WINDOW)).isInstanceOf(InvalidTransferException.class);
	}

	@Test
	void theReasonHasAtMost140Characters() {
		assertThat(completed().reverse(COMPLETED, "operador1", "x".repeat(140), WINDOW).reversalReason()).hasSize(140);
		assertThatThrownBy(() -> completed().reverse(COMPLETED, "operador1", "x".repeat(141), WINDOW))
			.isInstanceOf(InvalidTransferException.class);
	}

	@Test
	void reversalDataExistsOnlyInReversedTransfers() {
		Transfer base = completed();

		// REVERSADA without date or operator, and reversal data on a COMPLETADA, are impossible states.
		assertThatThrownBy(() -> new Transfer(base.id(), base.customerId(), base.sourceAccountId(),
				base.destinationAccountId(), base.destinationLast4(), base.amount(), base.description(),
				TransferStatus.REVERSADA, null, base.createdAt(), COMPLETED, null, "operador1", null, null))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> new Transfer(base.id(), base.customerId(), base.sourceAccountId(),
				base.destinationAccountId(), base.destinationLast4(), base.amount(), base.description(),
				TransferStatus.REVERSADA, null, base.createdAt(), COMPLETED, COMPLETED, null, null, null))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> new Transfer(base.id(), base.customerId(), base.sourceAccountId(),
				base.destinationAccountId(), base.destinationLast4(), base.amount(), base.description(),
				TransferStatus.COMPLETADA, null, base.createdAt(), COMPLETED, COMPLETED, "operador1", null, null))
			.isInstanceOf(InvalidTransferException.class);
		assertThatThrownBy(() -> new Transfer(base.id(), base.customerId(), base.sourceAccountId(),
				base.destinationAccountId(), base.destinationLast4(), base.amount(), base.description(),
				TransferStatus.COMPLETADA, null, base.createdAt(), COMPLETED, null, null, "motivo", null))
			.isInstanceOf(InvalidTransferException.class);
	}

}

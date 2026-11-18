package py.bancoprueba.banking.transfers.framework.adapters.output.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/** Names, tags and the after-commit rule of the Micrometer adapter. */
class MicrometerTransferMetricsAdapterTest {

	private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

	private final MicrometerTransferMetricsAdapter adapter = new MicrometerTransferMetricsAdapter(registry);

	private double count(String status, String reason) {
		return registry.get("banking.transfers").tags("status", status, "reason", reason).counter().count();
	}

	@Test
	void countsByStatusAndReason() {
		adapter.completed();
		adapter.rejected(RejectionReason.DAILY_LIMIT_EXCEEDED);
		adapter.rejected(RejectionReason.DAILY_LIMIT_EXCEEDED);

		assertThat(count("COMPLETADA", "none")).isEqualTo(1);
		assertThat(count("RECHAZADA", "DAILY_LIMIT_EXCEEDED")).isEqualTo(2);
	}

	@Test
	void theTimerPublishesP50P95AndP99() {
		adapter.recordDuration(Duration.ofMillis(120));

		HistogramSnapshot snapshot = registry.get("banking.transfers.duration").timer().takeSnapshot();
		assertThat(snapshot.count()).isEqualTo(1);
		assertThat(Arrays.stream(snapshot.percentileValues()).map(p -> p.percentile()).toList())
			.containsExactly(0.5, 0.95, 0.99);
	}

	@Test
	void aReversalInsideATransactionIsCountedOnlyAfterTheCommit() {
		TransactionSynchronizationManager.initSynchronization();
		try {
			adapter.reversed();
			assertThat(registry.find("banking.transfers").tags("status", "REVERSADA").counter()).isNull();

			// A rollback never calls afterCommit, so nothing is counted.
			TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
			assertThat(registry.find("banking.transfers").tags("status", "REVERSADA").counter()).isNull();

			TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
			assertThat(count("REVERSADA", "none")).isEqualTo(1);
		}
		finally {
			TransactionSynchronizationManager.clearSynchronization();
		}
	}

	@Test
	void aReversalWithoutATransactionIsCountedAtOnce() {
		adapter.reversed();

		assertThat(count("REVERSADA", "none")).isEqualTo(1);
	}

}

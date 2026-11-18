package py.bancoprueba.banking.transfers.framework.adapters.output.metrics;

import java.time.Duration;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import py.bancoprueba.banking.transfers.application.ports.output.TransferMetricsOutputPort;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * Micrometer implementation of {@link TransferMetricsOutputPort} (RA4):
 * <ul>
 * <li>{@code banking.transfers{status,reason}}: {@code status} is COMPLETADA, RECHAZADA or REVERSADA and
 * {@code reason} the rejection reason or {@code none};</li>
 * <li>{@code banking.transfers.duration}: a timer with p50, p95 and p99.</li>
 * </ul>
 * A reversal runs inside its own transaction, so it is counted after the commit: a rollback is not counted.
 */
@Component
class MicrometerTransferMetricsAdapter implements TransferMetricsOutputPort {

	static final String TRANSFERS = "banking.transfers";

	static final String DURATION = "banking.transfers.duration";

	private static final String NO_REASON = "none";

	private final MeterRegistry registry;

	private final Timer timer;

	MicrometerTransferMetricsAdapter(MeterRegistry registry) {
		this.registry = registry;
		this.timer = Timer.builder(DURATION)
			.description("Time from a transfer request to its result")
			.publishPercentiles(0.5, 0.95, 0.99)
			.publishPercentileHistogram(false)
			.register(registry);
	}

	@Override
	public void completed() {
		count("COMPLETADA", NO_REASON);
	}

	@Override
	public void rejected(RejectionReason reason) {
		count("RECHAZADA", reason.name());
	}

	@Override
	public void reversed() {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					count("REVERSADA", NO_REASON);
				}
			});
		}
		else {
			count("REVERSADA", NO_REASON);
		}
	}

	@Override
	public void recordDuration(Duration duration) {
		timer.record(duration);
	}

	private void count(String status, String reason) {
		registry.counter(TRANSFERS, "status", status, "reason", reason).increment();
	}

}

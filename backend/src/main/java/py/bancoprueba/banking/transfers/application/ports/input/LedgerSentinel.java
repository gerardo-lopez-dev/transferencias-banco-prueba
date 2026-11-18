package py.bancoprueba.banking.transfers.application.ports.input;

import java.time.Duration;

import org.springframework.stereotype.Service;

import py.bancoprueba.banking.transfers.application.ports.output.TransferMetricsOutputPort;
import py.bancoprueba.banking.transfers.application.usecases.TransferCommand;
import py.bancoprueba.banking.transfers.application.usecases.TransferMoneyUseCase;
import py.bancoprueba.banking.transfers.application.usecases.TransferResult;

/**
 * The class that executes transfers (name fixed by the statement). It is NOT transactional on purpose: a
 * {@code @Transactional} method cannot survive its own rollback, and the duplicate-key path needs to roll back
 * and then read in a new transaction (D5):
 * <ol>
 * <li>{@link TransferExecution#execute} runs the transfer in one transaction;</li>
 * <li>if it reports that a concurrent request with the same key committed first, its transaction has already
 * been rolled back, so here we open a NEW read-only one and answer with what the first request left.</li>
 * </ol>
 * <p>
 * Metrics (RA4) are recorded here, after the commit of {@code execute}: only a request that produced its own
 * result counts as a transfer, and an idempotent replay does not. The duration covers every request, replays
 * included, since it is latency.
 */
@Service
public class LedgerSentinel implements TransferMoneyUseCase {

	private final TransferExecution execution;

	private final TransferMetricsOutputPort metrics;

	public LedgerSentinel(TransferExecution execution, TransferMetricsOutputPort metrics) {
		this.execution = execution;
		this.metrics = metrics;
	}

	@Override
	public TransferResult transfer(TransferCommand command) {
		long start = System.nanoTime();
		try {
			TransferExecution.Outcome outcome = execution.execute(command);
			if (outcome.fresh()) {
				count(outcome.result());
			}
			return outcome.result();
		}
		catch (DuplicateIdempotencyKeyException duplicate) {
			return execution.replay(duplicate.request());
		}
		finally {
			metrics.recordDuration(Duration.ofNanos(System.nanoTime() - start));
		}
	}

	private void count(TransferResult result) {
		switch (result) {
			case TransferResult.Completed completed -> metrics.completed();
			case TransferResult.Rejected rejected -> metrics.rejected(rejected.transfer().rejectionReason());
			case TransferResult.KeyReused reused -> {
				// Nothing was recorded, so it is not a transfer.
			}
		}
	}

}

package py.bancoprueba.banking.transfers.application.ports.input;

import org.springframework.stereotype.Service;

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
 */
@Service
public class LedgerSentinel implements TransferMoneyUseCase {

	private final TransferExecution execution;

	public LedgerSentinel(TransferExecution execution) {
		this.execution = execution;
	}

	@Override
	public TransferResult transfer(TransferCommand command) {
		try {
			return execution.execute(command);
		}
		catch (DuplicateIdempotencyKeyException duplicate) {
			return execution.replay(duplicate.request());
		}
	}

}

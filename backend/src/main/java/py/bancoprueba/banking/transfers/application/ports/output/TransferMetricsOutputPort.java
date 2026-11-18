package py.bancoprueba.banking.transfers.application.ports.output;

import java.time.Duration;

import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * Outbound port: operational counters of the transfers (RA4). The application never knows the metrics library.
 * Only low-cardinality values go in: never ids, accounts, customers or amounts.
 */
public interface TransferMetricsOutputPort {

	/** A transfer that this request completed (an idempotent replay is not counted). */
	void completed();

	/** A transfer that this request recorded as rejected, with the rule that stopped it. */
	void rejected(RejectionReason reason);

	/** A transfer that was reversed. The adapter counts it once the reversal transaction commits. */
	void reversed();

	/** How long a transfer request took, from the request to its result. */
	void recordDuration(Duration duration);

}

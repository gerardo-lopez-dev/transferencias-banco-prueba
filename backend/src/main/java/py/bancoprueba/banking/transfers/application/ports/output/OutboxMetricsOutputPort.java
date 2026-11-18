package py.bancoprueba.banking.transfers.application.ports.output;

/** Outbound port: operational counters of the outbox relay (RA4). Never ids, accounts or amounts. */
public interface OutboxMetricsOutputPort {

	/** An event that was delivered. */
	void published();

	/** An event that ran out of attempts and was left as {@code FAILED} (dead letter). */
	void failed();

}

package py.bancoprueba.banking.shared.events;

/** What happened to a transfer. The names are also the values of {@code tbq_outbox.event_type}. */
public enum TransferEventType {

	TRANSFER_COMPLETED, TRANSFER_REVERSED

}

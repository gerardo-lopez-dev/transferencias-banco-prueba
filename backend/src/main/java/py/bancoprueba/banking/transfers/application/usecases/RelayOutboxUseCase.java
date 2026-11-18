package py.bancoprueba.banking.transfers.application.usecases;

/** Use case: publish the outbox events that are due. A scheduler calls it every few seconds; tests call it by hand. */
public interface RelayOutboxUseCase {

	/** One batch, in one transaction. Returns how many events it took (published or failed). */
	int runOnce();

}

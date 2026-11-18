package py.bancoprueba.banking.notifications.framework.adapters.input.events;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.notifications.application.usecases.HandleTransferEventUseCase;
import py.bancoprueba.banking.shared.events.TransferEventMessage;

/**
 * Receives the transfer events from Spring's bus. It is synchronous: an exception of the use case goes back to the
 * publisher (the outbox relay), which then retries the event. It only translates the event into a use case call.
 */
@Component
class TransferEventListener {

	private final HandleTransferEventUseCase handle;

	TransferEventListener(HandleTransferEventUseCase handle) {
		this.handle = handle;
	}

	@EventListener
	void on(TransferEventMessage event) {
		handle.handle(event);
	}

}

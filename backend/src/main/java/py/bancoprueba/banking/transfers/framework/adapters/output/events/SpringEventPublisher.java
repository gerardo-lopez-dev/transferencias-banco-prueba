package py.bancoprueba.banking.transfers.framework.adapters.output.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.shared.events.TransferEventMessage;
import py.bancoprueba.banking.transfers.application.ports.output.TransferEventPublisher;

/**
 * Publishes on Spring's in-memory event bus. The listeners are SYNCHRONOUS: they run in the caller's thread, so an
 * exception of a listener comes out of {@link #publish} and the relay knows the event was not delivered.
 */
@Component
class SpringEventPublisher implements TransferEventPublisher {

	private final ApplicationEventPublisher events;

	SpringEventPublisher(ApplicationEventPublisher events) {
		this.events = events;
	}

	@Override
	public void publish(TransferEventMessage message) {
		events.publishEvent(message);
	}

}

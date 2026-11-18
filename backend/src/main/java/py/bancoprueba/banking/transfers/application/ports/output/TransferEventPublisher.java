package py.bancoprueba.banking.transfers.application.ports.output;

import py.bancoprueba.banking.shared.events.TransferEventMessage;

/**
 * Outbound port: delivers an event to whoever is interested. A normal return means it was delivered; an exception
 * means it was not, and the relay will try again (at-least-once). The first adapter uses Spring's event bus; a broker
 * would be another adapter of this same port.
 */
public interface TransferEventPublisher {

	void publish(TransferEventMessage message);

}

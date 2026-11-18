package py.bancoprueba.banking.notifications.application.usecases;

import py.bancoprueba.banking.shared.events.TransferEventMessage;

/** Use case: react to a transfer event. Receiving the same event again changes nothing (idempotent consumer). */
public interface HandleTransferEventUseCase {

	void handle(TransferEventMessage event);

}

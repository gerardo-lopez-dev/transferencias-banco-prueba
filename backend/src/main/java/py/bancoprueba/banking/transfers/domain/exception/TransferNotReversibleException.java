package py.bancoprueba.banking.transfers.domain.exception;

import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/** Only a {@code COMPLETADA} transfer can be reversed: a {@code PENDIENTE} or {@code RECHAZADA} one never moved money. */
public class TransferNotReversibleException extends RuntimeException {

	public TransferNotReversibleException(TransferStatus status) {
		super("A transfer in state " + status + " cannot be reversed", null, false, false);
	}

}

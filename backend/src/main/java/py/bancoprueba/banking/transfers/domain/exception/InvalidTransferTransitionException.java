package py.bancoprueba.banking.transfers.domain.exception;

import py.bancoprueba.banking.transfers.domain.vo.TransferStatus;

/** The transfer cannot move from its current state to the requested one. */
public class InvalidTransferTransitionException extends RuntimeException {

	public InvalidTransferTransitionException(TransferStatus from, TransferStatus to) {
		super("A transfer cannot go from " + from + " to " + to, null, false, false);
	}

}

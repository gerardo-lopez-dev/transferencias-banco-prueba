package py.bancoprueba.banking.transfers.framework.adapters.input.rest;

import java.util.UUID;

import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/**
 * The controller's way to answer a business rejection (422): the advice turns it into problem+json. {@code transferId}
 * is {@code null} for a quote, which records nothing.
 */
class TransferRejectedException extends RuntimeException {

	private final RejectionReason reason;

	private final UUID transferId;

	TransferRejectedException(RejectionReason reason, UUID transferId) {
		super(reason.name(), null, false, false);
		this.reason = reason;
		this.transferId = transferId;
	}

	RejectionReason reason() {
		return reason;
	}

	UUID transferId() {
		return transferId;
	}

}

package py.bancoprueba.banking.transfers.domain.vo;

/** State of an outbox event: waiting (or waiting for a retry), delivered, or given up after too many attempts. */
public enum OutboxStatus {

	PENDING, PUBLISHED, FAILED

}

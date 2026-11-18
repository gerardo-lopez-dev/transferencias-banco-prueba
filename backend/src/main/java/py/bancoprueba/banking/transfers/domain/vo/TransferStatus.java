package py.bancoprueba.banking.transfers.domain.vo;

/** State of a transfer. The Spanish names are fixed by the statement of the test (CONSTITUTION §VIII.2). */
public enum TransferStatus {
	PENDIENTE, COMPLETADA, RECHAZADA, REVERSADA
}

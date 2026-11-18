package py.bancoprueba.banking.transfers.framework.adapters.input.rest.request;

import jakarta.validation.constraints.Size;

/**
 * Optional body of the reversal, as in the contract. The reason is free text that may hold personal data, so it is
 * kept with the transfer and never logged or audited: {@code toString} hides it.
 */
public record ReversalRequest(@Size(max = 140, message = "Máximo 140 caracteres.") String reason) {

	@Override
	public String toString() {
		return "ReversalRequest[]";
	}

}

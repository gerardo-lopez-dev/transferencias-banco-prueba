package py.bancoprueba.banking.claims.framework.adapters.input.rest.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import py.bancoprueba.banking.claims.domain.vo.ClaimText;

/** Body of {@code POST /api/v1/claims/classify}. {@code toString} hides the text: it may hold personal data. */
public record ClaimRequest(
		@NotNull(message = "Es obligatorio.") @Size(min = ClaimText.MIN_LENGTH, max = ClaimText.MAX_LENGTH,
				message = "Debe tener entre 10 y 2000 caracteres.") String text) {

	public ClaimText toClaimText() {
		return new ClaimText(text);
	}

	@Override
	public String toString() {
		return "ClaimRequest[]";
	}

}

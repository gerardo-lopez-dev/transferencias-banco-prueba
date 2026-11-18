package py.bancoprueba.banking.authentication.framework.adapters.input.rest.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/** Login body. {@code toString} never includes the password. */
public record LoginRequest(
		@NotBlank(message = "Ingresá tu usuario.") @Size(max = 50, message = "Máximo 50 caracteres.") String username,
		@NotEmpty(message = "Ingresá tu contraseña.") @Size(max = 128, message = "Máximo 128 caracteres.") String password) {

	@Override
	public String toString() {
		return "LoginRequest[username=" + username + ", password=****]";
	}

}

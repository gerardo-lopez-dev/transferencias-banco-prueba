package py.bancoprueba.banking.authentication.framework.adapters.input.rest.response;

import py.bancoprueba.banking.authentication.domain.vo.Role;

/** Login result. {@code toString} never includes the token. */
public record LoginResponse(String accessToken, String tokenType, long expiresIn, String username, Role role) {

	@Override
	public String toString() {
		return "LoginResponse[accessToken=****, expiresIn=" + expiresIn + ", username=" + username + ", role=" + role
				+ "]";
	}

}

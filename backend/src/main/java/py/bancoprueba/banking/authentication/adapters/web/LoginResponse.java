package py.bancoprueba.banking.authentication.adapters.web;

import py.bancoprueba.banking.authentication.domain.Role;

/** Login result. {@code toString} never includes the token. */
record LoginResponse(String accessToken, String tokenType, long expiresIn, String username, Role role) {

	@Override
	public String toString() {
		return "LoginResponse[accessToken=****, expiresIn=" + expiresIn + ", username=" + username + ", role=" + role
				+ "]";
	}

}

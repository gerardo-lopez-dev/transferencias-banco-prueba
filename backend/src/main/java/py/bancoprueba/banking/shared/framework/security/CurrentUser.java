package py.bancoprueba.banking.shared.framework.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

/** The username of the request, taken from the token and never from the request data (CONSTITUTION §II.1). */
public final class CurrentUser {

	private CurrentUser() {
	}

	/** Every token we issue has the claim; if it does not, the token is inconsistent and gets a 403. */
	public static String username(Jwt jwt) {
		String username = jwt.getClaimAsString(JwtClaims.USERNAME);
		if (username == null || username.isBlank()) {
			throw new AccessDeniedException("Token without username");
		}
		return username;
	}

}

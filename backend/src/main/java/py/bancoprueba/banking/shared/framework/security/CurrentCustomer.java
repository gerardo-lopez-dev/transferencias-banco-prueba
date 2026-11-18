package py.bancoprueba.banking.shared.framework.security;

import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The customer of the request, taken from the token and never from the request data (CONSTITUTION §II.1).
 */
public final class CurrentCustomer {

	private CurrentCustomer() {
	}

	/** A CLIENTE token always has the claim; if it does not, the token is inconsistent and gets a 403. */
	public static UUID id(Jwt jwt) {
		String claim = jwt.getClaimAsString(JwtClaims.CUSTOMER_ID);
		if (claim == null) {
			throw new AccessDeniedException("Token without customer");
		}
		try {
			return UUID.fromString(claim);
		}
		catch (IllegalArgumentException e) {
			throw new AccessDeniedException("Token with an invalid customer");
		}
	}

}

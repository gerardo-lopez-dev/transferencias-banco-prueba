package py.bancoprueba.banking.support;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import py.bancoprueba.banking.shared.framework.security.JwtClaims;

/** Signs real access tokens (with the application's own encoder) for customers that tests create themselves. */
public final class TestTokens {

	private TestTokens() {
	}

	/** {@code Bearer <jwt>} of a CLIENTE for the given customer, valid for five minutes. */
	public static String customer(JwtEncoder encoder, UUID customerId, String username) {
		return sign(encoder, "CLIENTE", customerId, username);
	}

	/** {@code Bearer <jwt>} of an OPERADOR (no customer). */
	public static String operator(JwtEncoder encoder) {
		return sign(encoder, "OPERADOR", null, "operador-test");
	}

	private static String sign(JwtEncoder encoder, String role, UUID customerId, String username) {
		Instant now = Instant.now();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
			.issuer(JwtClaims.ISSUER)
			.audience(List.of(JwtClaims.AUDIENCE))
			.subject(UUID.randomUUID().toString())
			.claim(JwtClaims.ROLE, role)
			.claim(JwtClaims.USERNAME, username)
			.issuedAt(now)
			.expiresAt(now.plusSeconds(300));
		if (customerId != null) {
			claims.claim(JwtClaims.CUSTOMER_ID, customerId.toString());
		}
		String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
			.getTokenValue();
		return "Bearer " + token;
	}

}

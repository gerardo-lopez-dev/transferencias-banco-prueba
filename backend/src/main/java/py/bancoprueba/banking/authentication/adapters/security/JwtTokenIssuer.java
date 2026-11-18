package py.bancoprueba.banking.authentication.adapters.security;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.authentication.domain.IssuedToken;
import py.bancoprueba.banking.authentication.domain.Role;
import py.bancoprueba.banking.authentication.domain.TokenIssuer;
import py.bancoprueba.banking.authentication.domain.User;
import py.bancoprueba.banking.shared.security.JwtClaims;
import py.bancoprueba.banking.shared.security.JwtProperties;

/** Issues the HS256 access token (D2). {@code customer_id} is present only for CLIENTE. */
@Component
class JwtTokenIssuer implements TokenIssuer {

	private final JwtEncoder encoder;

	private final JwtProperties properties;

	private final Clock clock;

	JwtTokenIssuer(JwtEncoder encoder, JwtProperties properties, Clock clock) {
		this.encoder = encoder;
		this.properties = properties;
		this.clock = clock;
	}

	@Override
	public IssuedToken issue(User user) {
		Instant now = clock.instant();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
			.issuer(JwtClaims.ISSUER)
			.audience(List.of(JwtClaims.AUDIENCE))
			.subject(user.id().toString())
			.claim(JwtClaims.USERNAME, user.username())
			.claim(JwtClaims.ROLE, user.role().name())
			.issuedAt(now)
			.expiresAt(now.plus(properties.ttl()))
			.id(UUID.randomUUID().toString());
		if (user.role() == Role.CLIENTE && user.customerId() != null) {
			claims.claim(JwtClaims.CUSTOMER_ID, user.customerId().toString());
		}
		String token = encoder
			.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
			.getTokenValue();
		return new IssuedToken(token, properties.ttl().toSeconds());
	}

}

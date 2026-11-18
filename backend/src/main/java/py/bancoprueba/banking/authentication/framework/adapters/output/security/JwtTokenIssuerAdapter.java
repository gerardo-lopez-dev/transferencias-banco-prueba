package py.bancoprueba.banking.authentication.framework.adapters.output.security;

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

import py.bancoprueba.banking.authentication.domain.vo.IssuedToken;
import py.bancoprueba.banking.authentication.domain.vo.Role;
import py.bancoprueba.banking.authentication.application.ports.output.TokenIssuerOutputPort;
import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.shared.framework.security.JwtClaims;
import py.bancoprueba.banking.shared.framework.security.JwtProperties;

/** Issues the HS256 access token (D2). {@code customer_id} is present only for CLIENTE. */
@Component
public class JwtTokenIssuerAdapter implements TokenIssuerOutputPort {

	private final JwtEncoder encoder;

	private final JwtProperties properties;

	private final Clock clock;

	JwtTokenIssuerAdapter(JwtEncoder encoder, JwtProperties properties, Clock clock) {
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

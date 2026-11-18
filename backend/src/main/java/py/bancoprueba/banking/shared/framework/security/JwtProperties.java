package py.bancoprueba.banking.shared.framework.security;

import java.time.Duration;
import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT settings, validated at startup (fail fast, ADR-005).
 *
 * @param secret base64-encoded HS256 key (at least 32 bytes once decoded), from {@code JWT_SECRET}
 * @param ttl    access token lifetime; greater than zero and at most {@link #MAX_TTL}
 */
@ConfigurationProperties("banking.jwt")
public record JwtProperties(String secret, Duration ttl) {

	public static final Duration MAX_TTL = Duration.ofMinutes(15);

	static final int MIN_SECRET_BYTES = 32;

	public JwtProperties {
		if (secret == null || secret.isBlank()) {
			throw new IllegalArgumentException(
					"JWT_SECRET is required: a base64 value of at least 32 bytes (openssl rand -base64 48)");
		}
		byte[] decoded;
		try {
			decoded = Base64.getDecoder().decode(secret.strip());
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("JWT_SECRET is not valid base64 (openssl rand -base64 48)");
		}
		if (decoded.length < MIN_SECRET_BYTES) {
			throw new IllegalArgumentException("JWT_SECRET must decode to at least " + MIN_SECRET_BYTES
					+ " bytes, but has " + decoded.length + " (openssl rand -base64 48)");
		}
		if (ttl == null || ttl.isZero() || ttl.isNegative() || ttl.compareTo(MAX_TTL) > 0) {
			throw new IllegalArgumentException("banking.jwt.ttl must be greater than 0 and at most " + MAX_TTL
					+ ", but is " + ttl);
		}
	}

	public SecretKey secretKey() {
		return new SecretKeySpec(Base64.getDecoder().decode(secret.strip()), "HmacSHA256");
	}

	/** Never prints the secret. */
	@Override
	public String toString() {
		return "JwtProperties[secret=****, ttl=" + ttl + "]";
	}

}

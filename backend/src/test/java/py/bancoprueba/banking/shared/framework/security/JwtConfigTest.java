package py.bancoprueba.banking.shared.framework.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;

class JwtConfigTest {

	private static final String VALID_SECRET = Base64.getEncoder().encodeToString(new byte[48]);

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

	@Configuration(proxyBeanMethods = false)
	@Import({ JwtConfig.class, ClockConfig.class })
	static class Config {
	}

	@Configuration(proxyBeanMethods = false)
	@Import(JwtConfig.class)
	static class FixedClockConfig {

		@Bean
		Clock clock() {
			return Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
		}

	}

	private static String rootMessage(Throwable failure) {
		Throwable t = failure;
		while (t.getCause() != null) {
			t = t.getCause();
		}
		return t.getMessage();
	}

	@Test
	void startsWithValidSecretAndDefaultTtl() {
		runner.withPropertyValues("banking.jwt.secret=" + VALID_SECRET, "banking.jwt.ttl=PT15M")
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context).hasSingleBean(JwtEncoder.class).hasSingleBean(JwtDecoder.class).hasSingleBean(Clock.class);
			});
	}

	@Test
	void failsWithoutSecret() {
		runner.withPropertyValues("banking.jwt.secret=", "banking.jwt.ttl=PT15M")
			.run(context -> assertThat(rootMessage(context.getStartupFailure())).contains("JWT_SECRET is required"));
	}

	@Test
	void failsWithShortSecret() {
		String shortSecret = Base64.getEncoder().encodeToString(new byte[31]);
		runner.withPropertyValues("banking.jwt.secret=" + shortSecret, "banking.jwt.ttl=PT15M")
			.run(context -> assertThat(rootMessage(context.getStartupFailure())).contains("at least 32 bytes"));
	}

	@Test
	void failsWithSecretThatIsNotBase64() {
		runner.withPropertyValues("banking.jwt.secret=not base64 !!!", "banking.jwt.ttl=PT15M")
			.run(context -> assertThat(rootMessage(context.getStartupFailure())).contains("not valid base64"));
	}

	@Test
	void failsWhenTtlExceedsFifteenMinutes() {
		runner.withPropertyValues("banking.jwt.secret=" + VALID_SECRET, "banking.jwt.ttl=PT16M")
			.run(context -> assertThat(rootMessage(context.getStartupFailure())).contains("at most PT15M"));
	}

	@Test
	void failsWhenTtlIsNotPositive() {
		runner.withPropertyValues("banking.jwt.secret=" + VALID_SECRET, "banking.jwt.ttl=PT0S")
			.run(context -> assertThat(rootMessage(context.getStartupFailure())).contains("greater than 0"));
	}

	@Test
	void secretIsNeverPrinted() {
		assertThat(new JwtProperties(VALID_SECRET, java.time.Duration.ofMinutes(5)).toString())
			.doesNotContain(VALID_SECRET);
	}

	@Test
	void decoderAcceptsTokenWithinClockSkewAndRejectsOlder() {
		// Clock fixed at 00:00:00; token expires 20 s before it (inside the 30 s skew) or 60 s before (outside).
		new ApplicationContextRunner().withUserConfiguration(FixedClockConfig.class)
			.withPropertyValues("banking.jwt.secret=" + VALID_SECRET, "banking.jwt.ttl=PT15M")
			.run(context -> {
				JwtEncoder encoder = context.getBean(JwtEncoder.class);
				JwtDecoder decoder = context.getBean(JwtDecoder.class);
				Instant now = Instant.parse("2026-01-01T00:00:00Z");
				assertThat(decoder.decode(token(encoder, now.minusSeconds(120), now.minusSeconds(20))).getSubject())
					.isEqualTo("u1");
				org.assertj.core.api.Assertions
					.assertThatThrownBy(() -> decoder.decode(token(encoder, now.minusSeconds(120), now.minusSeconds(60))))
					.isInstanceOf(org.springframework.security.oauth2.jwt.JwtValidationException.class);
			});
	}

	@Test
	void roleClaimBecomesAuthority() {
		runner.withPropertyValues("banking.jwt.secret=" + VALID_SECRET, "banking.jwt.ttl=PT15M").run(context -> {
			@SuppressWarnings("unchecked")
			Converter<Jwt, AbstractAuthenticationToken> converter = context.getBean(Converter.class);
			Instant now = Instant.now();
			Jwt jwt = context.getBean(JwtDecoder.class)
				.decode(token(context.getBean(JwtEncoder.class), now, now.plusSeconds(60)));
			assertThat(converter.convert(jwt).getAuthorities()).extracting(Object::toString)
				.contains("ROLE_OPERADOR");
		});
	}

	private static String token(JwtEncoder encoder, Instant issuedAt, Instant expiresAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(JwtClaims.ISSUER)
			.audience(List.of(JwtClaims.AUDIENCE))
			.subject("u1")
			.claim(JwtClaims.ROLE, "OPERADOR")
			.issuedAt(issuedAt)
			.expiresAt(expiresAt)
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
	}

}

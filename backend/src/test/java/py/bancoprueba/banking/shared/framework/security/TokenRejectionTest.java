package py.bancoprueba.banking.shared.framework.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import py.bancoprueba.banking.TestcontainersConfiguration;

/**
 * Every token that is not valid, signed by us, current, with our issuer and audience, is a 401 problem+json.
 * {@code /api/v1/accounts} has no controller yet: a valid token passes security and gets a 404.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TokenRejectionTest {

	private static final String PROTECTED = "/api/v1/accounts";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JwtEncoder encoder;

	private JwtClaimsSet.Builder validClaims() {
		Instant now = Instant.now();
		return JwtClaimsSet.builder()
			.issuer(JwtClaims.ISSUER)
			.audience(List.of(JwtClaims.AUDIENCE))
			.subject("aaaaaaaa-0000-0000-0000-000000000001")
			.claim(JwtClaims.ROLE, "CLIENTE")
			.claim(JwtClaims.CUSTOMER_ID, "11111111-1111-1111-1111-111111111111")
			.issuedAt(now)
			.expiresAt(now.plusSeconds(300));
	}

	private String sign(JwtEncoder with, JwtClaimsSet claims) {
		return with.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
	}

	private static String base64Url(String json) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}

	private ResultActions call(String authorization) throws Exception {
		var request = get(PROTECTED);
		if (authorization != null) {
			request.header(HttpHeaders.AUTHORIZATION, authorization);
		}
		return mvc.perform(request);
	}

	private void assertUnauthorizedProblem(ResultActions result) throws Exception {
		result.andExpect(status().isUnauthorized())
			.andExpect(content().contentTypeCompatibleWith("application/problem+json"))
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.status").value(401))
			.andExpect(jsonPath("$.correlationId").isNotEmpty())
			.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
	}

	@Test
	void validTokenPassesSecurity() throws Exception {
		call("Bearer " + sign(encoder, validClaims().build())).andExpect(status().isOk());
	}

	@Test
	void missingAuthorizationHeaderIsRejected() throws Exception {
		assertUnauthorizedProblem(call(null));
	}

	@Test
	void garbageTokenIsRejected() throws Exception {
		assertUnauthorizedProblem(call("Bearer not-a-jwt"));
	}

	@Test
	void nonBearerSchemeIsRejected() throws Exception {
		assertUnauthorizedProblem(call("Basic Y2xpZW50ZTE6eA=="));
	}

	@Test
	void expiredTokenIsRejected() throws Exception {
		Instant past = Instant.now().minusSeconds(3600);
		JwtClaimsSet claims = validClaims().issuedAt(past.minusSeconds(900)).expiresAt(past).build();
		assertUnauthorizedProblem(call("Bearer " + sign(encoder, claims)));
	}

	@Test
	void tamperedPayloadIsRejected() throws Exception {
		String[] parts = sign(encoder, validClaims().build()).split("\\.");
		String forgedPayload = base64Url("{\"iss\":\"banco-prueba-api\",\"aud\":[\"banking\"],\"sub\":\"x\","
				+ "\"role\":\"OPERADOR\",\"exp\":" + Instant.now().plusSeconds(300).getEpochSecond() + "}");
		assertUnauthorizedProblem(call("Bearer " + parts[0] + "." + forgedPayload + "." + parts[2]));
	}

	@Test
	void tokenSignedWithAnotherKeyIsRejected() throws Exception {
		JwtEncoder other = new NimbusJwtEncoder(
				new ImmutableSecret<>(new SecretKeySpec(new byte[48], "HmacSHA256")));
		assertUnauthorizedProblem(call("Bearer " + sign(other, validClaims().build())));
	}

	@Test
	void algNoneIsRejected() throws Exception {
		String payload = base64Url("{\"iss\":\"banco-prueba-api\",\"aud\":[\"banking\"],\"sub\":\"x\","
				+ "\"role\":\"OPERADOR\",\"exp\":" + Instant.now().plusSeconds(300).getEpochSecond() + "}");
		String token = base64Url("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "." + payload + ".";
		assertUnauthorizedProblem(call("Bearer " + token));
	}

	@Test
	void wrongIssuerIsRejected() throws Exception {
		assertUnauthorizedProblem(call("Bearer " + sign(encoder, validClaims().issuer("evil-issuer").build())));
	}

	@Test
	void wrongAudienceIsRejected() throws Exception {
		assertUnauthorizedProblem(
				call("Bearer " + sign(encoder, validClaims().audience(List.of("other-app")).build())));
	}

}

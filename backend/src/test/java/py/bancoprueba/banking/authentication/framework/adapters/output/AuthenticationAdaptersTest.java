package py.bancoprueba.banking.authentication.framework.adapters.output;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import py.bancoprueba.banking.TestcontainersConfiguration;
import py.bancoprueba.banking.authentication.domain.vo.IssuedToken;
import py.bancoprueba.banking.authentication.application.ports.output.PasswordVerifierOutputPort;
import py.bancoprueba.banking.authentication.domain.vo.Role;
import py.bancoprueba.banking.authentication.application.ports.output.TokenIssuerOutputPort;
import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.application.ports.output.UserOutputPort;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AuthenticationAdaptersTest {

	@Autowired
	private UserOutputPort users;

	@Autowired
	private PasswordVerifierOutputPort verifier;

	@Autowired
	private TokenIssuerOutputPort issuer;

	@Autowired
	private JwtDecoder decoder;

	@Test
	void findsSeedCustomerUser() {
		User user = users.findByUsername("cliente1").orElseThrow();
		assertThat(user.role()).isEqualTo(Role.CLIENTE);
		assertThat(user.customerId()).isEqualTo(UUID.fromString("11111111-1111-1111-1111-111111111111"));
		assertThat(user.active()).isTrue();
		assertThat(user.passwordHash()).startsWith("{argon2}");
	}

	@Test
	void findsSeedOperatorWithoutCustomer() {
		User user = users.findByUsername("operador1").orElseThrow();
		assertThat(user.role()).isEqualTo(Role.OPERADOR);
		assertThat(user.customerId()).isNull();
	}

	@Test
	void unknownUserIsEmpty() {
		assertThat(users.findByUsername("nobody")).isEmpty();
	}

	@Test
	void seedPasswordMatchesAndWrongOneDoesNot() {
		User user = users.findByUsername("cliente1").orElseThrow();
		assertThat(verifier.matches("Cliente1!2026", user.passwordHash())).isTrue();
		assertThat(verifier.matches("wrong", user.passwordHash())).isFalse();
	}

	@Test
	void hashRoundTripsWithTheVerifier() {
		String hash = verifier.hash("Some-Pass-1");
		assertThat(hash).startsWith("{argon2}$argon2id$v=19$m=19456,t=2,p=1$");
		assertThat(verifier.matches("Some-Pass-1", hash)).isTrue();
	}

	@Test
	void issuesCustomerTokenWithCustomerId() {
		User user = users.findByUsername("cliente1").orElseThrow();
		IssuedToken token = issuer.issue(user);
		Jwt jwt = decoder.decode(token.value());
		assertThat(token.expiresIn()).isEqualTo(900);
		assertThat(jwt.getClaimAsString("iss")).isEqualTo("banco-prueba-api");
		assertThat(jwt.getAudience()).containsExactly("banking");
		assertThat(jwt.getSubject()).isEqualTo(user.id().toString());
		assertThat(jwt.<String>getClaim("preferred_username")).isEqualTo("cliente1");
		assertThat(jwt.<String>getClaim("role")).isEqualTo("CLIENTE");
		assertThat(jwt.<String>getClaim("customer_id")).isEqualTo(user.customerId().toString());
		assertThat(jwt.getId()).isNotBlank();
	}

	@Test
	void operatorTokenHasNoCustomerId() {
		Jwt jwt = decoder.decode(issuer.issue(users.findByUsername("operador1").orElseThrow()).value());
		assertThat(jwt.<String>getClaim("role")).isEqualTo("OPERADOR");
		assertThat(jwt.hasClaim("customer_id")).isFalse();
	}

}

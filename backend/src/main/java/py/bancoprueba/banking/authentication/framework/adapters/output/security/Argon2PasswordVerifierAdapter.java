package py.bancoprueba.banking.authentication.framework.adapters.output.security;

import java.util.Map;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import py.bancoprueba.banking.authentication.application.ports.output.PasswordVerifierOutputPort;

/**
 * Argon2id with the OWASP parameters (m=19456 KiB, t=2, p=1). Stored hashes carry the {@code {argon2}}
 * prefix, so the algorithm can be changed later without invalidating existing ones (ADR-006).
 */
@Component
public class Argon2PasswordVerifierAdapter implements PasswordVerifierOutputPort {

	private static final String ID = "argon2";

	private final PasswordEncoder encoder = new DelegatingPasswordEncoder(ID,
			Map.of(ID, new Argon2PasswordEncoder(16, 32, 1, 19456, 2)));

	@Override
	public boolean matches(String rawPassword, String passwordHash) {
		return encoder.matches(rawPassword, passwordHash);
	}

	@Override
	public String hash(String rawPassword) {
		return encoder.encode(rawPassword);
	}

}

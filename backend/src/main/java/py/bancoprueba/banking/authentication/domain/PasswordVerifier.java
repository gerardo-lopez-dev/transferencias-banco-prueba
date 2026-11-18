package py.bancoprueba.banking.authentication.domain;

/** Outbound port: password hashing and verification (Argon2id, ADR-006). */
public interface PasswordVerifier {

	boolean matches(String rawPassword, String passwordHash);

	/** Hashes with the same algorithm and parameters used to verify. */
	String hash(String rawPassword);

}

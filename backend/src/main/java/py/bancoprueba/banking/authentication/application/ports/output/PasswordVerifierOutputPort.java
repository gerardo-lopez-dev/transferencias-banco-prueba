package py.bancoprueba.banking.authentication.application.ports.output;

/** Outbound port: password hashing and verification (Argon2id, ADR-006). */
public interface PasswordVerifierOutputPort {

	boolean matches(String rawPassword, String passwordHash);

	/** Hashes with the same algorithm and parameters used to verify. */
	String hash(String rawPassword);

}

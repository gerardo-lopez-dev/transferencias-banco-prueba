package py.bancoprueba.banking.shared.framework.security;

/** Names and fixed values of the claims of the access token (ADR-005). */
public final class JwtClaims {

	public static final String ISSUER = "banco-prueba-api";

	public static final String AUDIENCE = "banking";

	public static final String USERNAME = "preferred_username";

	public static final String ROLE = "role";

	public static final String CUSTOMER_ID = "customer_id";

	private JwtClaims() {
	}

}

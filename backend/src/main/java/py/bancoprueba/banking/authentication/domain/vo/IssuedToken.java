package py.bancoprueba.banking.authentication.domain.vo;

/**
 * An issued access token.
 *
 * @param value     the signed token (opaque to callers; never log it)
 * @param expiresIn lifetime in seconds
 */
public record IssuedToken(String value, long expiresIn) {

	@Override
	public String toString() {
		return "IssuedToken[expiresIn=" + expiresIn + "]";
	}

}

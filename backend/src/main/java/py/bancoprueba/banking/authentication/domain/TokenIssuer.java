package py.bancoprueba.banking.authentication.domain;

/** Outbound port: access token issuance (JWT, ADR-005). */
public interface TokenIssuer {

	IssuedToken issue(User user);

}

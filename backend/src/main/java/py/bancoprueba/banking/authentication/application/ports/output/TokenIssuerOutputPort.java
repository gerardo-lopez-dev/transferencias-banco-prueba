package py.bancoprueba.banking.authentication.application.ports.output;

import py.bancoprueba.banking.authentication.domain.entity.User;
import py.bancoprueba.banking.authentication.domain.vo.IssuedToken;

/** Outbound port: access token issuance (JWT, ADR-005). */
public interface TokenIssuerOutputPort {

	IssuedToken issue(User user);

}

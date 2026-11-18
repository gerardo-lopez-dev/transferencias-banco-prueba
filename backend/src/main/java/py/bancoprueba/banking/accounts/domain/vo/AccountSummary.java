package py.bancoprueba.banking.accounts.domain.vo;

import java.util.Objects;
import java.util.UUID;

/**
 * What another module may know about an account it does not own: enough to validate a transfer destination
 * (it exists, which currency, whether it is active), and no balance or owner.
 */
public record AccountSummary(UUID id, AccountNumber number, Currency currency, AccountStatus status) {

	public AccountSummary {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(number, "number");
		Objects.requireNonNull(currency, "currency");
		Objects.requireNonNull(status, "status");
	}

	public boolean isActive() {
		return status == AccountStatus.ACTIVE;
	}

}

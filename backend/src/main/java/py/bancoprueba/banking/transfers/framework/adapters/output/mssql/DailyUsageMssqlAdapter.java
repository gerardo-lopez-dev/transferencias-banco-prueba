package py.bancoprueba.banking.transfers.framework.adapters.output.mssql;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import py.bancoprueba.banking.accounts.domain.exception.CurrencyMismatchException;
import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;
import py.bancoprueba.banking.transfers.application.ports.output.DailyUsageOutputPort;

/**
 * The daily usage row is the lock of the limit. {@code UPDLOCK} makes two lockers exclude each other (instead of both
 * taking a shared lock and deadlocking when they update), {@code HOLDLOCK} keeps the lock until the end of the
 * transaction, even for a row that does not exist yet (key-range lock), so two requests cannot both create it.
 * All SQL is parameterized; the CHAR(3) currency is cast on the parameter so the index can still be used.
 */
@Repository
class DailyUsageMssqlAdapter implements DailyUsageOutputPort {

	private static final String LOCK = """
			SELECT total FROM transfers.tbq_daily_usage WITH (UPDLOCK, HOLDLOCK, ROWLOCK)
			WHERE customer_id = :customerId AND currency = CAST(:currency AS CHAR(3)) AND business_day = :businessDay
			""";

	private static final String CREATE_IF_ABSENT = """
			INSERT INTO transfers.tbq_daily_usage (customer_id, currency, business_day, total)
			SELECT :customerId, CAST(:currency AS CHAR(3)), :businessDay, 0
			WHERE NOT EXISTS (
				SELECT 1 FROM transfers.tbq_daily_usage WITH (UPDLOCK, HOLDLOCK, ROWLOCK)
				WHERE customer_id = :customerId AND currency = CAST(:currency AS CHAR(3)) AND business_day = :businessDay)
			""";

	private static final String ADD = """
			UPDATE transfers.tbq_daily_usage SET total = total + :amount
			WHERE customer_id = :customerId AND currency = CAST(:currency AS CHAR(3)) AND business_day = :businessDay
			""";

	private static final String SUBTRACT = """
			UPDATE transfers.tbq_daily_usage SET total = total - :amount
			WHERE customer_id = :customerId AND currency = CAST(:currency AS CHAR(3)) AND business_day = :businessDay
			""";

	private final EntityManager entityManager;

	DailyUsageMssqlAdapter(EntityManager entityManager) {
		this.entityManager = entityManager;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Money lockForUpdate(UUID customerId, Currency currency, LocalDate businessDay) {
		List<?> rows = select(customerId, currency, businessDay);
		if (rows.isEmpty()) {
			entityManager.createNativeQuery(CREATE_IF_ABSENT)
				.setParameter("customerId", customerId)
				.setParameter("currency", currency.name())
				.setParameter("businessDay", businessDay)
				.executeUpdate();
			rows = select(customerId, currency, businessDay);
		}
		return new Money((BigDecimal) rows.getFirst(), currency);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(UUID customerId, Currency currency, LocalDate businessDay, Money amount) {
		if (amount.currency() != currency) {
			throw new CurrencyMismatchException("The amount is in " + amount.currency() + ", not in " + currency);
		}
		int rows = entityManager.createNativeQuery(ADD)
			.setParameter("amount", amount.amount())
			.setParameter("customerId", customerId)
			.setParameter("currency", currency.name())
			.setParameter("businessDay", businessDay)
			.executeUpdate();
		if (rows != 1) {
			throw new IllegalStateException("The daily usage must be locked (lockForUpdate) before adding to it");
		}
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void subtract(UUID customerId, Currency currency, LocalDate businessDay, Money amount) {
		if (amount.currency() != currency) {
			throw new CurrencyMismatchException("The amount is in " + amount.currency() + ", not in " + currency);
		}
		// total >= 0 is a CHECK of the table: a total that would go negative means the usage and the transfers
		// disagree, and the database refuses it (the reversal rolls back).
		int rows = entityManager.createNativeQuery(SUBTRACT)
			.setParameter("amount", amount.amount())
			.setParameter("customerId", customerId)
			.setParameter("currency", currency.name())
			.setParameter("businessDay", businessDay)
			.executeUpdate();
		if (rows != 1) {
			throw new IllegalStateException("The daily usage must be locked (lockForUpdate) before subtracting from it");
		}
	}

	private List<?> select(UUID customerId, Currency currency, LocalDate businessDay) {
		return entityManager.createNativeQuery(LOCK)
			.setParameter("customerId", customerId)
			.setParameter("currency", currency.name())
			.setParameter("businessDay", businessDay)
			.getResultList();
	}

}

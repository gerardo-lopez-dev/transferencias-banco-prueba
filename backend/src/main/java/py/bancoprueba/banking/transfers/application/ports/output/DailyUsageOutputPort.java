package py.bancoprueba.banking.transfers.application.ports.output;

import java.time.LocalDate;
import java.util.UUID;

import py.bancoprueba.banking.accounts.domain.vo.Currency;
import py.bancoprueba.banking.accounts.domain.vo.Money;

/**
 * Outbound port: how much a customer has transferred in a currency on a business day (Paraguay time). The row of
 * that day is the lock that serializes the daily limit (D6): two transfers of the same customer, even from different
 * accounts, cannot check the limit at the same time. Both methods need the caller's transaction.
 */
public interface DailyUsageOutputPort {

	/**
	 * Locks the usage of the day until the end of the transaction and returns the total so far ({@code 0} if the day
	 * had no row: it is created inside the same lock). A second caller for the same customer, currency and day waits
	 * until the first one commits or rolls back, and then sees its total.
	 */
	Money lockForUpdate(UUID customerId, Currency currency, LocalDate businessDay);

	/**
	 * Adds the amount to the total of the day.
	 *
	 * @throws RuntimeException (a programming error) if {@link #lockForUpdate} was not called first for that day
	 */
	void add(UUID customerId, Currency currency, LocalDate businessDay, Money amount);

	/**
	 * Takes the amount off the total of the day (a reversal gives the limit back to the day in which the transfer
	 * was completed). The total can never go below zero: the database refuses it (CHECK), which would mean the
	 * usage and the transfers disagree.
	 *
	 * @throws RuntimeException if {@link #lockForUpdate} was not called first, or the day has no row
	 */
	void subtract(UUID customerId, Currency currency, LocalDate businessDay, Money amount);

}

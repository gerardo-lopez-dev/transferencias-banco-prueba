package py.bancoprueba.banking.accounts.domain.vo;

import java.time.LocalDate;

import py.bancoprueba.banking.accounts.domain.exception.InvalidDateRangeException;

/**
 * Calendar days, both ends inclusive and both optional ({@code null} means no bound). The days are in the
 * bank's time zone: turning them into instants is the job of the {@code BusinessCalendar} port.
 */
public record DateRange(LocalDate from, LocalDate to) {

	public DateRange {
		if (from != null && to != null && from.isAfter(to)) {
			throw new InvalidDateRangeException();
		}
	}

	public static DateRange unbounded() {
		return new DateRange(null, null);
	}

}

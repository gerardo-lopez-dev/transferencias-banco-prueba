package py.bancoprueba.banking.accounts.application.ports.output;

import java.time.Instant;
import java.time.LocalDate;

/** Outbound port: the calendar of the bank, which lives in Paraguay time, not in UTC. */
public interface BusinessCalendar {

	/** The instant when the given day starts in the bank's time zone. */
	Instant startOfDay(LocalDate day);

}

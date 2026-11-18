package py.bancoprueba.banking.accounts.framework.adapters.output.calendar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Component;

import py.bancoprueba.banking.accounts.application.ports.output.BusinessCalendar;

/**
 * The bank's calendar in Paraguay time ({@code America/Asuncion}). The zone rules (and any change of
 * daylight saving time) come from {@code java.time}, never from a hand-written offset.
 */
@Component
class ParaguayBusinessCalendar implements BusinessCalendar {

	private static final ZoneId ZONE = ZoneId.of("America/Asuncion");

	@Override
	public Instant startOfDay(LocalDate day) {
		return day.atStartOfDay(ZONE).toInstant();
	}

}

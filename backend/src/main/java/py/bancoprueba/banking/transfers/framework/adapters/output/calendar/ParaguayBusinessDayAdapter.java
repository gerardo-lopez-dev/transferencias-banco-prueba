package py.bancoprueba.banking.transfers.framework.adapters.output.calendar;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Component;

import py.bancoprueba.banking.transfers.application.ports.output.BusinessDayOutputPort;

/** The business day in Paraguay time ({@code America/Asuncion}); the zone rules come from {@code java.time}. */
@Component
class ParaguayBusinessDayAdapter implements BusinessDayOutputPort {

	private static final ZoneId ZONE = ZoneId.of("America/Asuncion");

	private final Clock clock;

	ParaguayBusinessDayAdapter(Clock clock) {
		this.clock = clock;
	}

	@Override
	public LocalDate today() {
		return LocalDate.now(clock.withZone(ZONE));
	}

	@Override
	public LocalDate dayOf(Instant instant) {
		return instant.atZone(ZONE).toLocalDate();
	}

}

package py.bancoprueba.banking.accounts.framework.adapters.output.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class ParaguayBusinessCalendarTest {

	private final ParaguayBusinessCalendar calendar = new ParaguayBusinessCalendar();

	@Test
	void aParaguayDayStartsAtThreeAmUtc() {
		assertThat(calendar.startOfDay(LocalDate.of(2026, 11, 10))).isEqualTo(Instant.parse("2026-11-10T03:00:00Z"));
	}

	@Test
	void consecutiveDaysAreTwentyFourHoursApart() {
		Instant start = calendar.startOfDay(LocalDate.of(2026, 11, 10));
		Instant next = calendar.startOfDay(LocalDate.of(2026, 11, 11));
		assertThat(next).isEqualTo(start.plusSeconds(24 * 3600));
	}

}

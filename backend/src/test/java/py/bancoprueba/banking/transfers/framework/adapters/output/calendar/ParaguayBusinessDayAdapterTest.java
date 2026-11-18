package py.bancoprueba.banking.transfers.framework.adapters.output.calendar;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** The business day is the one of Paraguay (UTC-3 in November), not the UTC one. */
class ParaguayBusinessDayAdapterTest {

	private final ParaguayBusinessDayAdapter adapter = new ParaguayBusinessDayAdapter(
			Clock.fixed(Instant.parse("2026-11-18T02:59:59Z"), ZoneOffset.UTC));

	@Test
	void todayIsTheParaguayDayNotTheUtcOne() {
		assertThat(adapter.today()).isEqualTo(LocalDate.of(2026, 11, 17));
	}

	@Test
	void dayOfAnInstantUsesParaguayTimeAroundMidnight() {
		assertThat(adapter.dayOf(Instant.parse("2026-11-18T02:59:59.999Z"))).isEqualTo(LocalDate.of(2026, 11, 17));
		assertThat(adapter.dayOf(Instant.parse("2026-11-18T03:00:00Z"))).isEqualTo(LocalDate.of(2026, 11, 18));
	}

}

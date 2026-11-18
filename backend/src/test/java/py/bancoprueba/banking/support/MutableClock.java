package py.bancoprueba.banking.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * A clock the test moves by hand, to test the 24-hour window of a reversal exactly. It starts at the real time and then
 * stays where the test leaves it. Never used by the production code: it comes only from {@link MutableClockConfiguration}.
 */
public final class MutableClock extends Clock {

	private volatile Instant now = Clock.systemUTC().instant();

	public void set(Instant instant) {
		this.now = instant;
	}

	public void advance(Duration duration) {
		this.now = now.plus(duration);
	}

	@Override
	public ZoneId getZone() {
		return ZoneOffset.UTC;
	}

	@Override
	public Clock withZone(ZoneId zone) {
		return Clock.fixed(now, zone);
	}

	@Override
	public Instant instant() {
		return now;
	}

}

package py.bancoprueba.banking.transfers.application.ports.output;

import java.time.Instant;
import java.time.LocalDate;

/** Outbound port: which business day it is. The bank lives in Paraguay time, not in UTC (daily limit, D6). */
public interface BusinessDayOutputPort {

	/** Today's date in the bank's time zone. */
	LocalDate today();

	/** The business day (bank's time zone) in which that instant falls. */
	LocalDate dayOf(Instant instant);

}

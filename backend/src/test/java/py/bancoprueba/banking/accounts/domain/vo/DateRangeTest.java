package py.bancoprueba.banking.accounts.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import py.bancoprueba.banking.accounts.domain.exception.InvalidDateRangeException;

class DateRangeTest {

	@Test
	void acceptsAnyCombinationOfBounds() {
		assertThat(DateRange.unbounded()).isEqualTo(new DateRange(null, null));
		assertThat(new DateRange(LocalDate.of(2026, 11, 1), null).to()).isNull();
		assertThat(new DateRange(null, LocalDate.of(2026, 11, 1)).from()).isNull();
	}

	@Test
	void aSingleDayIsValid() {
		LocalDate day = LocalDate.of(2026, 11, 10);
		assertThat(new DateRange(day, day).from()).isEqualTo(day);
	}

	@Test
	void rejectsStartAfterEnd() {
		assertThatThrownBy(() -> new DateRange(LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 10)))
			.isInstanceOf(InvalidDateRangeException.class);
	}

}

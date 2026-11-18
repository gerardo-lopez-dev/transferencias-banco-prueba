package py.bancoprueba.banking.accounts.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import py.bancoprueba.banking.accounts.domain.exception.InvalidPageRequestException;

class PageRequestTest {

	@Test
	void acceptsTheLimits() {
		assertThat(new PageRequest(0, 1).size()).isEqualTo(1);
		assertThat(new PageRequest(7, 100).offset()).isEqualTo(700);
	}

	@Test
	void rejectsANegativePage() {
		assertThatThrownBy(() -> new PageRequest(-1, 20)).isInstanceOfSatisfying(InvalidPageRequestException.class,
				e -> assertThat(e.field()).isEqualTo("page"));
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, -5, 101 })
	void rejectsASizeOutOfRange(int size) {
		assertThatThrownBy(() -> new PageRequest(0, size)).isInstanceOfSatisfying(InvalidPageRequestException.class,
				e -> assertThat(e.field()).isEqualTo("size"));
	}

}

package py.bancoprueba.banking.accounts.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class EntryPageTest {

	@Test
	void totalPagesRoundsUp() {
		assertThat(new EntryPage(List.of(), 0, 10, 25).totalPages()).isEqualTo(3);
		assertThat(new EntryPage(List.of(), 0, 10, 30).totalPages()).isEqualTo(3);
		assertThat(new EntryPage(List.of(), 0, 10, 1).totalPages()).isEqualTo(1);
	}

	@Test
	void noItemsMeansNoPages() {
		assertThat(new EntryPage(List.of(), 0, 20, 0).totalPages()).isZero();
	}

}

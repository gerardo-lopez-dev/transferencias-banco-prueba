package py.bancoprueba.banking.transfers.domain.vo;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** One page of a list, plus how many items exist in total. {@code page} counts from 0. */
public record Paged<T>(List<T> items, int page, int size, long totalItems) {

	public Paged {
		items = List.copyOf(Objects.requireNonNull(items, "items"));
	}

	public int totalPages() {
		return (int) ((totalItems + size - 1) / size);
	}

	/** The same page with each item turned into another one. */
	public <R> Paged<R> map(Function<? super T, ? extends R> mapper) {
		return new Paged<>(items.stream().<R>map(mapper).toList(), page, size, totalItems);
	}

}

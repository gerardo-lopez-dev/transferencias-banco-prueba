package py.bancoprueba.banking.accounts.domain.vo;

import py.bancoprueba.banking.accounts.domain.exception.InvalidPageRequestException;

/** Which page to read: {@code page} counts from 0 and {@code size} is between 1 and 100. */
public record PageRequest(int page, int size) {

	public static final int DEFAULT_SIZE = 20;

	public static final int MAX_SIZE = 100;

	public PageRequest {
		if (page < 0) {
			throw new InvalidPageRequestException("page", "The page cannot be negative");
		}
		if (size < 1 || size > MAX_SIZE) {
			throw new InvalidPageRequestException("size", "The page size must be between 1 and " + MAX_SIZE);
		}
	}

	public long offset() {
		return (long) page * size;
	}

}

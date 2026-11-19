package py.bancoprueba.banking.shared.framework.web;

import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.MDC;

/**
 * Per-request correlation id, kept in the MDC so logs, audit events and error bodies share it.
 */
public final class CorrelationId {

	public static final String HEADER = "X-Correlation-Id";

	public static final String MDC_KEY = "correlationId";

	/** 1 to 64 letters, digits or hyphens (a UUID fits): no spaces or CR/LF that could forge log lines or headers. */
	private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

	private CorrelationId() {
	}

	/** The correlation id of the current request, if the request went through the filter. */
	public static Optional<String> current() {
		return Optional.ofNullable(MDC.get(MDC_KEY));
	}

	static boolean isValid(String value) {
		return value != null && VALID.matcher(value).matches();
	}

}

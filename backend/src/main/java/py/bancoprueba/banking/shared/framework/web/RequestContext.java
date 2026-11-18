package py.bancoprueba.banking.shared.framework.web;

import org.slf4j.MDC;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Facts about the current request, so use cases do not need to know HTTP.
 */
public final class RequestContext {

	private RequestContext() {
	}

	/**
	 * Address of the TCP connection. Never read from {@code X-Forwarded-For} or {@code Forwarded}: the
	 * client controls those headers. Null outside a request.
	 */
	public static String clientIp() {
		RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
		if (attributes instanceof ServletRequestAttributes servlet) {
			return servlet.getRequest().getRemoteAddr();
		}
		return null;
	}

	/** Correlation id from the MDC, null when the request did not go through the filter. */
	public static String correlationId() {
		return MDC.get(CorrelationId.MDC_KEY);
	}

}

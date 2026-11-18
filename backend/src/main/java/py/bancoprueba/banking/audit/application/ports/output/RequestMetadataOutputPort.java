package py.bancoprueba.banking.audit.application.ports.output;

/**
 * Output port: metadata of the request being served, needed to enrich audit events without the
 * application knowing HTTP.
 */
public interface RequestMetadataOutputPort {

	/** Client IP of the current request, or {@code null} when called outside a request. */
	String clientIp();

	/** Correlation id of the current request, or {@code null} when called outside a request. */
	String correlationId();

}

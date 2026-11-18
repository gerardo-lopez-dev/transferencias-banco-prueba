package py.bancoprueba.banking.audit.framework.adapters.output.web;

import org.springframework.stereotype.Component;

import py.bancoprueba.banking.audit.application.ports.output.RequestMetadataOutputPort;
import py.bancoprueba.banking.shared.framework.web.RequestContext;

/** Reads the request metadata from the shared web request context. */
@Component
public class RequestMetadataWebAdapter implements RequestMetadataOutputPort {

	@Override
	public String clientIp() {
		return RequestContext.clientIp();
	}

	@Override
	public String correlationId() {
		return RequestContext.correlationId();
	}

}

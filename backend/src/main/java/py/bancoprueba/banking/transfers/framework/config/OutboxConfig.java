package py.bancoprueba.banking.transfers.framework.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import py.bancoprueba.banking.transfers.domain.vo.RelayPolicy;

/** Wires the typed settings of the outbox, exposes the domain {@link RelayPolicy} and turns on {@code @Scheduled}. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxConfig {

	@Bean
	RelayPolicy relayPolicy(OutboxProperties properties) {
		return properties.toRelayPolicy();
	}

}

package py.bancoprueba.banking.transfers.framework.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import py.bancoprueba.banking.transfers.domain.vo.DailyLimit;
import py.bancoprueba.banking.transfers.domain.vo.ReversalWindow;

/** Wires the typed settings of transfers and exposes the domain {@link DailyLimit} and {@link ReversalWindow} as beans. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TransfersProperties.class)
public class TransfersConfig {

	@Bean
	DailyLimit dailyLimit(TransfersProperties properties) {
		return properties.toDailyLimit();
	}

	@Bean
	ReversalWindow reversalWindow(TransfersProperties properties) {
		return properties.toReversalWindow();
	}

}

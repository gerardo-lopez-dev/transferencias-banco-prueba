package py.bancoprueba.banking.authentication.framework.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import py.bancoprueba.banking.authentication.domain.vo.LoginThrottlePolicy;

/** Wires the typed settings of the login throttle and exposes the domain {@link LoginThrottlePolicy}. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LoginThrottleProperties.class)
public class AuthenticationConfig {

	@Bean
	LoginThrottlePolicy loginThrottlePolicy(LoginThrottleProperties properties) {
		return properties.toPolicy();
	}

}

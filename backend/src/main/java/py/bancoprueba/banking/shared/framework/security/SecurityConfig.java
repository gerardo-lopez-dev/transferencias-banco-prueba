package py.bancoprueba.banking.shared.framework.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security chains: stateless Bearer JWT (HS256) validation; per-role rules (accounts, transfers, claims and notifications are CLIENTE only, operations are OPERADOR only).
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

	/**
	 * Operations (RA4, D2): health, info and prometheus are open to the scraper, but only when Actuator has its own
	 * port ({@code management.server.port}). Actuator is not mapped on the API port then, so these paths answer 404
	 * there; without a management port this chain is not created and the paths stay behind the token.
	 */
	@Bean
	@Order(0)
	@ConditionalOnProperty("management.server.port")
	SecurityFilterChain managementFilterChain(HttpSecurity http) {
		http.securityMatcher("/actuator/health", "/actuator/health/**", "/actuator/info", "/actuator/prometheus")
			.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
		return http.build();
	}

	/** API docs are public only in the local profile. */
	@Bean
	@Order(1)
	@Profile("local")
	SecurityFilterChain documentationFilterChain(HttpSecurity http) {
		http.securityMatcher("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/openapi.yaml")
			.authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.GET).permitAll().anyRequest().denyAll())
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
		return http.build();
	}

	@Bean
	@Order(2)
	SecurityFilterChain apiFilterChain(HttpSecurity http, ProblemSecurityHandlers problemHandlers,
			Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter) {
		http.authorizeHttpRequests(auth -> auth
				.requestMatchers("/actuator/health/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
				.requestMatchers("/api/v1/accounts/**", "/api/v1/transfers/**", "/api/v1/claims/**", "/api/v1/notifications/**").hasRole("CLIENTE")
				.requestMatchers("/api/v1/operations/**").hasRole("OPERADOR")
				.anyRequest().authenticated())
			.httpBasic(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.oauth2ResourceServer(oauth -> oauth
				.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
				.authenticationEntryPoint(problemHandlers)
				.accessDeniedHandler(problemHandlers))
			.exceptionHandling(e -> e.authenticationEntryPoint(problemHandlers).accessDeniedHandler(problemHandlers))
			// Bearer API without cookies: CSRF does not apply.
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
		return http.build();
	}

}

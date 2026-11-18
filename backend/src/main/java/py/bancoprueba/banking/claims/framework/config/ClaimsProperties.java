package py.bancoprueba.banking.claims.framework.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Typed settings of the claims module (J4), validated at startup. The API key is not here: it is read only from the
 * environment ({@code ANTHROPIC_API_KEY}), so it can never be printed with the properties.
 *
 * @param mode {@code llm} (Claude if there is an API key, simulated if not) or {@code simulated} (never the network)
 * @param llm  settings of the model call
 */
@Validated
@ConfigurationProperties("banking.claims")
public record ClaimsProperties(@NotNull Mode mode, @NotNull @Valid Llm llm) {

	public enum Mode {
		LLM, SIMULATED
	}

	/**
	 * @param model     model id, for example {@code claude-opus-5-5}
	 * @param timeout   total time of the call: more than zero and less than 9 s, because the BFF cuts at 10 s
	 * @param maxTokens output limit of the call
	 * @param baseUrl   API address; tests point it to a fake server
	 */
	public record Llm(@NotBlank String model, @NotNull Duration timeout, @Positive long maxTokens,
			@NotBlank String baseUrl) {

		static final Duration TIMEOUT_LIMIT = Duration.ofSeconds(9);

		public Llm {
			if (timeout != null && (timeout.isZero() || timeout.isNegative() || timeout.compareTo(TIMEOUT_LIMIT) >= 0)) {
				throw new IllegalArgumentException("banking.claims.llm.timeout must be more than 0 and less than 9 seconds.");
			}
		}

	}

}

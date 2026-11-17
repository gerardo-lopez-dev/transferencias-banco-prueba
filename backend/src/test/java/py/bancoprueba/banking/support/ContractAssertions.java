package py.bancoprueba.banking.support;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers;
import org.springframework.test.web.servlet.ResultMatcher;

/**
 * Entry point for contract tests: validates MockMvc exchanges against {@code static/openapi.yaml}.
 */
public final class ContractAssertions {

	public static final String CONTRACT_LOCATION = "static/openapi.yaml";

	private static final OpenApiInteractionValidator VALIDATOR = OpenApiInteractionValidator
		.createFor(CONTRACT_LOCATION)
		.build();

	private ContractAssertions() {
	}

	public static OpenApiInteractionValidator validator() {
		return VALIDATOR;
	}

	/** Asserts that the request and the response conform to the OpenAPI contract. */
	public static ResultMatcher conformsToContract() {
		return OpenApiValidationMatchers.openApi().isValid(VALIDATOR);
	}

}

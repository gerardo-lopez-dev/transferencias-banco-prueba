package py.bancoprueba.banking;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces the hexagonal package structure (ADR-022): domain, application and framework hexagons,
 * dependencies pointing inwards, and business modules coupled only through use case interfaces.
 */
@AnalyzeClasses(packages = "py.bancoprueba.banking", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

	@ArchTest
	static final ArchRule domain_is_plain_java = noClasses()
			.that().resideInAPackage("..domain..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"..application..",
					"..framework..",
					"org.springframework..",
					"jakarta.persistence..",
					"jakarta.servlet..",
					"org.hibernate..",
					"java.sql..")
			.allowEmptyShould(true)
			.because("the domain hexagon is plain Java: it knows neither the outer hexagons nor any framework");

	@ArchTest
	static final ArchRule application_does_not_depend_on_framework = noClasses()
			.that().resideInAPackage("..application..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"..framework..",
					"jakarta.persistence..",
					"jakarta.servlet..",
					"org.hibernate..")
			.allowEmptyShould(true)
			.because("the application hexagon depends only on the domain and on its own ports "
					+ "(Spring @Service and @Transactional are allowed)");

	@ArchTest
	static final ArchRule application_does_not_know_the_metrics_library = noClasses()
			.that().resideInAPackage("..application..")
			.should().dependOnClassesThat().resideInAPackage("io.micrometer..")
			.allowEmptyShould(true)
			.because("metrics go through an output port (TransferMetricsOutputPort); only the adapter knows Micrometer (J7)");

	@ArchTest
	static final ArchRule jpa_entities_live_only_in_output_data_packages = classes()
			.that().areAnnotatedWith("jakarta.persistence.Entity")
			.should().resideInAPackage("..framework.adapters.output..data..")
			.allowEmptyShould(true)
			.because("persistence models must never leak into the domain or the application hexagons");

	@ArchTest
	static final ArchRule input_adapters_use_use_cases_not_input_ports = noClasses()
			.that().resideInAPackage("..framework.adapters.input..")
			.should().dependOnClassesThat().resideInAPackage("..application.ports.input..")
			.allowEmptyShould(true)
			.because("controllers call the XxxUseCase interface, never its XxxInputPort implementation");

	@ArchTest
	static final ArchRule frameworks_of_business_modules_are_independent = SlicesRuleDefinition.slices()
			.matching("py.bancoprueba.banking.(*).framework..")
			.should().notDependOnEachOther()
			.ignoreDependency(
					resideInAnyPackage("py.bancoprueba.banking.authentication..", "py.bancoprueba.banking.accounts..",
							"py.bancoprueba.banking.audit..", "py.bancoprueba.banking.transfers..",
							"py.bancoprueba.banking.claims..", "py.bancoprueba.banking.notifications.."),
					resideInAPackage("py.bancoprueba.banking.shared.."))
			.allowEmptyShould(true)
			.because("a module must not use the framework hexagon of another module (shared code is the exception)");

	@ArchTest
	static final ArchRule business_modules_only_use_use_cases_of_each_other = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.authentication..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.framework..")
			.allowEmptyShould(true)
			.because("a module talks to another one only through its application.usecases interfaces");

	@ArchTest
	static final ArchRule accounts_only_uses_audit_use_cases = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.accounts..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.framework..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication.framework..")
			.allowEmptyShould(true)
			.because("a module talks to another one only through its application.usecases interfaces");

	@ArchTest
	static final ArchRule audit_does_not_use_authentication_ports = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.audit..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication.framework..")
			.allowEmptyShould(true)
			.because("a module talks to another one only through its application.usecases interfaces");

	@ArchTest
	static final ArchRule transfers_only_uses_use_cases_of_other_modules = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.transfers..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.accounts.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.accounts.framework..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.framework..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication.framework..")
			.allowEmptyShould(true)
			.because("a module talks to another one only through its application.usecases interfaces "
					+ "(the value objects and entities of its domain, like Money, are the shared language)");

	@ArchTest
	static final ArchRule earlier_modules_do_not_know_transfers = noClasses()
			.that().resideInAnyPackage("py.bancoprueba.banking.authentication..", "py.bancoprueba.banking.accounts..",
					"py.bancoprueba.banking.audit..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.transfers..")
			.allowEmptyShould(true)
			.because("dependencies go only to earlier modules: authentication -> accounts -> audit -> transfers (CONSTITUTION §III.5)");

	@ArchTest
	static final ArchRule claims_only_uses_audit_use_cases = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.claims..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit.framework..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.accounts..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.transfers..")
			.allowEmptyShould(true)
			.because("claims is independent: it only talks to the audit module, through its application.usecases interface");

	@ArchTest
	static final ArchRule earlier_modules_do_not_know_claims = noClasses()
			.that().resideInAnyPackage("py.bancoprueba.banking.authentication..", "py.bancoprueba.banking.accounts..",
					"py.bancoprueba.banking.audit..", "py.bancoprueba.banking.transfers..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.claims..")
			.allowEmptyShould(true)
			.because("dependencies go only to earlier modules: authentication -> accounts -> audit -> transfers -> claims (CONSTITUTION §III.5)");

	@ArchTest
	static final ArchRule transfers_does_not_know_notifications = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.transfers..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.notifications..")
			.allowEmptyShould(true)
			.because("transfers publishes events; who consumes them is not its business. They share only the contract in shared.events (RFC-008)");

	@ArchTest
	static final ArchRule notifications_only_uses_account_use_cases_and_the_event_contract = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.notifications..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.transfers..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.claims..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.audit..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.authentication..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.accounts.application.ports..")
			.orShould().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.accounts.framework..")
			.allowEmptyShould(true)
			.because("notifications does not know transfers: it reacts to the contract in shared.events, and it reaches "
					+ "accounts only through its application.usecases interface (RFC-008)");

	@ArchTest
	static final ArchRule earlier_modules_do_not_know_notifications = noClasses()
			.that().resideInAnyPackage("py.bancoprueba.banking.authentication..", "py.bancoprueba.banking.accounts..",
					"py.bancoprueba.banking.audit..", "py.bancoprueba.banking.transfers..",
					"py.bancoprueba.banking.claims..")
			.should().dependOnClassesThat().resideInAPackage("py.bancoprueba.banking.notifications..")
			.allowEmptyShould(true)
			.because("dependencies go only to earlier modules: authentication -> accounts -> audit -> transfers -> claims -> notifications (CONSTITUTION §III.5)");

	@ArchTest
	static final ArchRule event_contracts_are_plain_java = noClasses()
			.that().resideInAPackage("py.bancoprueba.banking.shared.events..")
			.should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta..", "..framework..",
					"py.bancoprueba.banking.transfers..", "py.bancoprueba.banking.notifications..",
					"py.bancoprueba.banking.accounts..")
			.allowEmptyShould(true)
			.because("the event contract is what producer and consumer share: plain Java, no module, no framework");

	@ArchTest
	static final ArchRule only_the_masker_builds_masked_claim_text = noClasses()
			.that().resideOutsideOfPackage("py.bancoprueba.banking.claims.domain.vo")
			.should().callConstructor(py.bancoprueba.banking.claims.domain.vo.MaskedClaimText.class, String.class)
			.allowEmptyShould(true)
			.because("no classifier may be handed the original text: only the SensitiveDataMasker builds a MaskedClaimText (RF9 (a))");

	@ArchTest
	static final ArchRule the_llm_sdk_stays_in_the_llm_adapter_and_its_wiring = noClasses()
			.that().resideOutsideOfPackages("py.bancoprueba.banking.claims.framework.adapters.output.llm..",
					"py.bancoprueba.banking.claims.framework.config..")
			.should().dependOnClassesThat().resideInAPackage("com.anthropic..")
			.allowEmptyShould(true)
			.because("the provider SDK is an adapter detail (Strategy + Adapter, RF9)");
}

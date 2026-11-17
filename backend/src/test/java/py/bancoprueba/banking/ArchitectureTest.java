package py.bancoprueba.banking;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces the hexagonal architecture: the domain depends on neither frameworks nor
 * outer layers, and contexts are not coupled through their adapters.
 */
@AnalyzeClasses(packages = "py.bancoprueba.banking", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

	@ArchTest
	static final ArchRule domain_does_not_depend_on_frameworks = noClasses()
			.that().resideInAPackage("..domain..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"org.springframework..",
					"jakarta.persistence..",
					"jakarta.servlet..",
					"java.sql..",
					"org.hibernate..")
			.allowEmptyShould(true)
			.because("the domain is plain Java: it must not know frameworks or infrastructure technology");

	@ArchTest
	static final ArchRule domain_does_not_depend_on_outer_layers = noClasses()
			.that().resideInAPackage("..domain..")
			.should().dependOnClassesThat().resideInAnyPackage("..application..", "..adapters..")
			.allowEmptyShould(true)
			.because("dependencies point towards the domain, never from it outwards");

	@ArchTest
	static final ArchRule application_does_not_depend_on_adapters = noClasses()
			.that().resideInAPackage("..application..")
			.should().dependOnClassesThat().resideInAPackage("..adapters..")
			.allowEmptyShould(true)
			.because("use cases depend on ports (interfaces), not on concrete implementations");

	@ArchTest
	static final ArchRule adapters_of_one_context_do_not_use_another = SlicesRuleDefinition.slices()
			.matching("py.bancoprueba.banking.(*).adapters..")
			.should().notDependOnEachOther()
			.allowEmptyShould(true)
			.because("contexts communicate through ports, not through another context's adapters");
}

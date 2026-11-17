package py.bancoprueba.banca;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Hace cumplir la arquitectura hexagonal: el dominio no depende de frameworks ni de
 * capas externas, y los contextos no se acoplan por sus adaptadores.
 */
@AnalyzeClasses(packages = "py.bancoprueba.banca", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {

	@ArchTest
	static final ArchRule dominio_no_depende_de_frameworks = noClasses()
			.that().resideInAPackage("..dominio..")
			.should().dependOnClassesThat().resideInAnyPackage(
					"org.springframework..",
					"jakarta.persistence..",
					"jakarta.servlet..",
					"java.sql..",
					"org.hibernate..")
			.allowEmptyShould(true)
			.because("el dominio es Java puro: no debe conocer frameworks ni tecnología de infraestructura");

	@ArchTest
	static final ArchRule dominio_no_depende_de_capas_externas = noClasses()
			.that().resideInAPackage("..dominio..")
			.should().dependOnClassesThat().resideInAnyPackage("..aplicacion..", "..adaptadores..")
			.allowEmptyShould(true)
			.because("las dependencias apuntan hacia el dominio, nunca desde él hacia afuera");

	@ArchTest
	static final ArchRule aplicacion_no_depende_de_adaptadores = noClasses()
			.that().resideInAPackage("..aplicacion..")
			.should().dependOnClassesThat().resideInAPackage("..adaptadores..")
			.allowEmptyShould(true)
			.because("los casos de uso dependen de puertos (interfaces), no de implementaciones concretas");

	@ArchTest
	static final ArchRule adaptadores_de_un_contexto_no_usan_los_de_otro = SlicesRuleDefinition.slices()
			.matching("py.bancoprueba.banca.(*).adaptadores..")
			.should().notDependOnEachOther()
			.allowEmptyShould(true)
			.because("los contextos se comunican por puertos, no por los adaptadores de otro contexto");
}

package py.bancoprueba.banking.shared.framework.config;

import java.util.Set;

import org.springframework.boot.sql.init.dependency.AbstractBeansOfTypeDatabaseInitializerDetector;

/**
 * Tells Spring Boot that {@link ModuleMigrationsRunner} initializes the database, so
 * the JPA {@code EntityManagerFactory} (and therefore Hibernate's {@code ddl-auto: validate})
 * is created only after all modules have migrated. Registered in {@code META-INF/spring.factories}.
 */
public class ModuleMigrationsInitializerDetector extends AbstractBeansOfTypeDatabaseInitializerDetector {

	@Override
	protected Set<Class<?>> getDatabaseInitializerBeanTypes() {
		return Set.of(ModuleMigrationsRunner.class);
	}

}

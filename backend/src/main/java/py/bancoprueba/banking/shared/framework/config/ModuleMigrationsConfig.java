package py.bancoprueba.banking.shared.framework.config;

import java.util.List;

import javax.sql.DataSource;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BankingFlywayProperties.class)
public class ModuleMigrationsConfig {

	@Bean
	ModuleMigrationsRunner moduleMigrationsRunner(DataSource dataSource, BankingFlywayProperties properties) {
		List<ModuleMigration> migrations = properties.modules()
			.stream()
			.map(module -> ModuleMigration.of(module, properties.seedEnabled()))
			.toList();
		return new ModuleMigrationsRunner(dataSource, migrations);
	}

}

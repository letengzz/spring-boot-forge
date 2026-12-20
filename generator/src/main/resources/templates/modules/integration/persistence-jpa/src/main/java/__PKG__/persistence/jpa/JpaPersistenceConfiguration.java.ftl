package [=basePackage].persistence.jpa;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Makes Spring Boot scan this module's entities and repositories even though
 * the application main class lives in a narrower {@code application.*} package.
 */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackages = "[=basePackage].persistence.jpa")
@EnableJpaRepositories(basePackages = "[=basePackage].persistence.jpa")
public class JpaPersistenceConfiguration {
}

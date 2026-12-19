package [=basePackage].persistence.mp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers the module's MyBatis-Plus mappers outside the application main package. */
@Configuration(proxyBeanMethods = false)
@MapperScan("[=basePackage].persistence.mp")
public class MyBatisPlusPersistenceConfiguration {
}

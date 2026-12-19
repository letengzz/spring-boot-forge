package [=basePackage].persistence.flex;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/** Registers the module's MyBatis-Flex mappers outside the application main package. */
@Configuration(proxyBeanMethods = false)
@MapperScan("[=basePackage].persistence.flex")
public class MyBatisFlexPersistenceConfiguration {
}

package io.github.letengzz.forge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point. {@code proxyBeanMethods = false} keeps the context lean and native-image friendly.
 */
@SpringBootApplication(proxyBeanMethods = false)
public class ForgeApplication {

    public static void main(String[] args) {
        SpringApplication.run(ForgeApplication.class, args);
    }
}

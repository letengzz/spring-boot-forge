package io.github.letengzz.forge.application.mobile;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Mobile delivery application entry point. Same shared layers, a different
 * delivery surface with compact representations only.
 */
@SpringBootApplication(scanBasePackages = "io.github.letengzz.forge", proxyBeanMethods = false)
public class MobileApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(MobileApiApplication.class, args);
    }
}

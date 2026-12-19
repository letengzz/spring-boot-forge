package io.github.letengzz.forge.wizard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(proxyBeanMethods = false)
public class WizardApplication {

    public static void main(String[] args) {
        SpringApplication.run(WizardApplication.class, args);
    }
}

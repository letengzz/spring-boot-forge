package [=basePackage].application.admin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Admin delivery application entry point. Scans the shared base package so
 * platform, business and integration beans are available to every delivery form.
 */
@SpringBootApplication(scanBasePackages = "[=basePackage]", proxyBeanMethods = false)
public class AdminWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(AdminWebApplication.class, args);
    }
}

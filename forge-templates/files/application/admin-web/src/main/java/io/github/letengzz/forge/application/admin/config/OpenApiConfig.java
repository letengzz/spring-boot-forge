package io.github.letengzz.forge.application.admin.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springdoc.core.models.GroupedOpenApi;

/** Groups API docs so controllers can be explored in /swagger-ui.html. */
@Configuration
public class OpenApiConfig {

    @Bean
    GroupedOpenApi forgeApi() {
        return GroupedOpenApi.builder()
                .group("forge")
                .pathsToMatch("/api/**")
                .build();
    }
}

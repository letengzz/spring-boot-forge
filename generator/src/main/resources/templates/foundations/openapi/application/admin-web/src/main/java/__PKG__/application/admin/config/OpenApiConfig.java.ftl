package [=basePackage].application.admin.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Groups API docs so controllers can be explored in /swagger-ui.html. */
@Configuration
public class OpenApiConfig {

    @Bean
    GroupedOpenApi apiDocs() {
        return GroupedOpenApi.builder()
                .group("[=projectName]")
                .pathsToMatch("/api/**")
                .build();
    }
}

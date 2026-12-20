package [=basePackage].application.mobile.config;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Allowed origins are configured via forge.cors.allowed-origins
 * (comma-separated, default local dev servers). Credentials are off by default;
 * enable forge.cors.allow-credentials=true only for explicit origins (never "*").
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    @Value("${forge.cors.allowed-origins:http://localhost:3000,http://localhost:5173}")
    private List<String> allowedOrigins;

    @Value("${forge.cors.allow-credentials:false}")
    private boolean allowCredentials;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "API-Version", "Accept")
                .allowCredentials(allowCredentials)
                .maxAge(3600);
    }
}

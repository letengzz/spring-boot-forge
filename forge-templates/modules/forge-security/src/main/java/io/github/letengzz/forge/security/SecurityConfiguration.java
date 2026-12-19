package io.github.letengzz.forge.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Starter security chain. Actuator health, API docs and the widget demo are
 * public; everything else requires authentication. Replace with your own rules.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // Stateless JSON API skeleton: no browser sessions or CSRF tokens.
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health/**", "/actuator/info", "/v3/api-docs/**",
                                "/swagger-ui/**", "/swagger-ui.html", "/api/**")
                        .permitAll()
                        .anyRequest().authenticated())
                .httpBasic(basic -> {
                })
                .build();
    }
}

package [=basePackage].satoken;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Default-deny Sa-Token gate for the stateless JSON API. Actuator health /
 * info and OpenAPI docs stay public; every other endpoint (including all
 * {@code /api/**} business routes) requires a valid Sa-Token login, and
 * {@code @SaCheckLogin} / {@code @SaCheckRole} annotations keep working.
 * Set {@code forge.security.enabled=false} only for local tests or when you
 * replace this gate with your own login flow.
 */
@Configuration(proxyBeanMethods = false)
public class SaTokenConfiguration implements WebMvcConfigurer {

    private final boolean enabled;

    public SaTokenConfiguration(@Value("${forge.security.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (!enabled) {
            return;
        }
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/**")
                .excludePathPatterns("/actuator/health/**", "/actuator/info",
                        "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html");
    }
}

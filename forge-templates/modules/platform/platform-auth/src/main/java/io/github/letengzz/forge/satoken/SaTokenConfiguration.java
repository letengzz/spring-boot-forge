package io.github.letengzz.forge.satoken;

import cn.dev33.satoken.interceptor.SaInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers Sa-Token's annotation support without forcing a global login gate.
 * Protect endpoints explicitly with {@code @SaCheckLogin} / {@code @SaCheckRole}
 * on controllers; this keeps the generated skeleton runnable out of the box.
 */
@Configuration
public class SaTokenConfiguration implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor());
    }
}

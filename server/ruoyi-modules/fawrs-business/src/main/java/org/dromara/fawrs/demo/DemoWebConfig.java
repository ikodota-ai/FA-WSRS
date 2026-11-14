package org.dromara.fawrs.demo;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 演示模式拦截器注册（M13）
 */
@Configuration
@RequiredArgsConstructor
public class DemoWebConfig implements WebMvcConfigurer {

    private final DemoReadonlyInterceptor demoReadonlyInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(demoReadonlyInterceptor).addPathPatterns("/**");
    }
}

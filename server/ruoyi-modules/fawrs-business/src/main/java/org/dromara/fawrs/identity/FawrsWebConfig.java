package org.dromara.fawrs.identity;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 门店端拦截器注册
 */
@Configuration
@RequiredArgsConstructor
public class FawrsWebConfig implements WebMvcConfigurer {

    private final StoreAuthInterceptor storeAuthInterceptor;
    private final RenewalModeInterceptor renewalModeInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(storeAuthInterceptor)
            .addPathPatterns("/store-api/**")
            .excludePathPatterns("/store-api/auth/login", "/store-api/auth/brand", "/store-api/auth/logout");
        registry.addInterceptor(renewalModeInterceptor)
            .addPathPatterns("/system/**", "/monitor/**", "/tool/**", "/fawrs/**");
    }
}

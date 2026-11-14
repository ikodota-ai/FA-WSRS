package org.dromara.fawrs.license;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 许可只读拦截器注册（全局；白名单在拦截器内部判定）
 */
@Configuration
@RequiredArgsConstructor
public class LicenseWebConfig implements WebMvcConfigurer {

    private final LicenseReadonlyInterceptor licenseReadonlyInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(licenseReadonlyInterceptor).addPathPatterns("/**");
    }
}

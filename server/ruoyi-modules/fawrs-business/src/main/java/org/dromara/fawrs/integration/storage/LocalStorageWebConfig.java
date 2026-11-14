package org.dromara.fawrs.integration.storage;

import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;
import java.nio.file.Paths;

/**
 * 本地存储静态资源映射（/file/** → 本地目录）
 */
@Configuration
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fawrs.integration.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalStorageWebConfig implements WebMvcConfigurer {

    private final IntegrationProperties properties;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String dir = Paths.get(properties.getStorage().getLocalDir()).toAbsolutePath().normalize().toString();
        registry.addResourceHandler(properties.getStorage().getLocalUrlPrefix() + "**")
            .addResourceLocations("file:" + dir + File.separator);
    }
}

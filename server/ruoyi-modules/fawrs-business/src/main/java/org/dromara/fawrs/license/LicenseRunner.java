package org.dromara.fawrs.license;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * 启动时授权校验：on-invalid=exit 且许可无效时拒绝启动；否则降级只读继续运行
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LicenseRunner implements ApplicationRunner {

    private final LicenseProperties properties;
    private final LicenseService licenseService;
    private final ConfigurableApplicationContext context;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled()) {
            return;
        }
        LicenseStatus status = licenseService.refresh();
        if (status == LicenseStatus.VALID) {
            return;
        }
        if ("exit".equalsIgnoreCase(properties.getOnInvalid())) {
            log.error("[LICENSE] 许可无效（{}），按策略 on-invalid=exit 拒绝启动", status);
            int code = org.springframework.boot.SpringApplication.exit(context, () -> 1);
            System.exit(code);
        }
        log.warn("[LICENSE] 许可无效（{}），按策略 on-invalid=readonly 进入只读模式", status);
    }
}

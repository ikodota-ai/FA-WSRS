package org.dromara.fawrs.demo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.fawrs.demo.showcase.DemoShowcaseSeeder;
import org.dromara.fawrs.demo.showcase.DemoShowcaseDb;
import org.dromara.common.core.exception.ServiceException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 演示数据每日重置（M13 reset 模式）
 * 每分钟巡检：mode=reset 且当前时刻 ≥ 配置时刻 且今日未重置 → 执行 ClassPath 种子 SQL
 * （sql/fawrs-demo-seed.sql 自包含「清演示租户数据 + 重插基线」，JdbcTemplate 原生执行绕过租户插件）；
 * Redis 标记防当日重复，SETNX 锁防多实例并发。另提供手动触发（平台端「立即重置」）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoResetService {

    private static final String SEED_SCRIPT = "sql/fawrs-demo-seed.sql";
    private static final String LAST_RESET_KEY = "global:fawrs:demo:last-reset-date";
    private static final String RESET_LOCK_KEY = "global:fawrs:demo:reset-lock";

    private final DemoModeService demoModeService;
    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final DemoShowcaseSeeder showcaseSeeder;

    /**
     * 每分钟巡检是否到点重置（reset 模式）
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 120_000)
    public void scheduledReset() {
        if (!DemoModeService.MODE_RESET.equals(demoModeService.mode())) {
            return;
        }
        LocalTime resetAt = LocalTime.parse(demoModeService.resetTime());
        if (LocalTime.now().isBefore(resetAt)) {
            return;
        }
        String today = LocalDate.now().toString();
        if (today.equals(RedisUtils.getCacheObject(LAST_RESET_KEY))) {
            return;
        }
        reset("每日定时 " + demoModeService.resetTime());
    }

    /**
     * 立即重置（平台端手动；无论模式，只要种子在即可执行）
     *
     * @return 执行的 SQL 语句数
     */
    public int reset(String trigger) {
        Boolean locked = RedisUtils.setObjectIfAbsent(RESET_LOCK_KEY, String.valueOf(System.currentTimeMillis()),
            Duration.ofMinutes(10));
        if (Boolean.FALSE.equals(locked)) {
            log.warn("[DEMO] 重置进行中，跳过本次触发（{}）", trigger);
            return 0;
        }
        long start = System.currentTimeMillis();
        try {
            boolean showcase = demoModeService.demoTenants().contains(DemoShowcaseDb.TENANT_ID);
            if (showcase) {
                showcaseSeeder.seed();
            }
            if (demoModeService.demoTenants().stream().anyMatch(id -> !DemoShowcaseDb.TENANT_ID.equals(id))) {
                resetLegacySql();
            }
            RedisUtils.setCacheObject(LAST_RESET_KEY, LocalDate.now().toString(), Duration.ofDays(2));
            clearDemoCache();
            log.info("[DEMO] 演示数据已重置（{}，耗时 {}ms）", trigger, System.currentTimeMillis() - start);
            return 1;
        } catch (ServiceException e) {
            log.error("[DEMO] 演示重置被阻止（{}）：{}", trigger, e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("[DEMO] 演示数据重置失败（{}）：{}", trigger, e.getMessage(), e);
            return 0;
        } finally {
            RedisUtils.deleteObject(RESET_LOCK_KEY);
        }
    }

    private void resetLegacySql() throws Exception {
        ClassPathResource seed = new ClassPathResource(SEED_SCRIPT);
        if (!seed.exists()) {
            log.error("[DEMO] 演示种子缺失 {}（重置跳过）", SEED_SCRIPT);
            return;
        }
        try (Connection connection = dataSource.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                ScriptUtils.executeSqlScript(connection, seed);
                connection.commit();
            } catch (Exception e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        }
    }

    /**
     * 重置后清演示租户 Redis 业务缓存（企微 token/二维码计数等，登录态不动）
     */
    private void clearDemoCache() {
        for (String tenantId : demoModeService.demoTenants()) {
            if (StringUtils.isBlank(tenantId)) {
                continue;
            }
            RedisUtils.deleteObject("global:fawrs:wework:access_token:" + tenantId);
        }
    }
}

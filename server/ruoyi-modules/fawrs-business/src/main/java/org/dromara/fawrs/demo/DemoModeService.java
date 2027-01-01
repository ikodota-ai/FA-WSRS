package org.dromara.fawrs.demo;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.system.domain.SysConfig;
import org.dromara.system.mapper.SysConfigMapper;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 演示模式（M13）：后台「参数设置」三键配置
 * fawrs.demo.mode=off 关闭（默认）/ readonly 演示租户只读 / reset 可写+每日自动重置；
 * fawrs.demo.tenants 演示租户号逗号列表；fawrs.demo.reset-time 每日重置时刻（HH:mm）
 *
 * 读取链路自管缓存（global: 前缀 30s TTL）：sys_config 带 tenant_id（平台行 000000），
 * 框架 @Cacheable 按租户隔离缓存前缀，跨租户读取会查到空行且配置变更刷新不到——
 * 故直查库（TenantHelper.ignore 跳过 SQL 租户条件）+ global 缓存（变更 30s 内全平台生效）
 */
@Service
@RequiredArgsConstructor
public class DemoModeService {

    public static final String KEY_MODE = "fawrs.demo.mode";
    public static final String KEY_TENANTS = "fawrs.demo.tenants";
    public static final String KEY_RESET_TIME = "fawrs.demo.reset-time";
    public static final String KEY_READONLY_USERS = "fawrs.demo.readonly-users";

    public static final String MODE_OFF = "off";
    public static final String MODE_READONLY = "readonly";
    public static final String MODE_RESET = "reset";

    /** 配置缓存 key 前缀（global: 免租户隔离；改配置后删除对应 key 立即生效，否则 30s TTL 兜底） */
    public static final String CACHE_KEY_PREFIX = "global:fawrs:demo:config:";

    private final SysConfigMapper configMapper;

    /**
     * 当前演示模式（非法值按 off 处理）
     */
    public String mode() {
        String mode = StringUtils.blankToDefault(configValue(KEY_MODE), MODE_OFF).trim();
        if (!MODE_READONLY.equals(mode) && !MODE_RESET.equals(mode)) {
            return MODE_OFF;
        }
        return mode;
    }

    /**
     * 演示租户号集合
     */
    public Set<String> demoTenants() {
        String value = configValue(KEY_TENANTS);
        if (StringUtils.isBlank(value)) {
            return Set.of();
        }
        return Arrays.stream(value.split(","))
            .map(String::trim).filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 是否演示租户且演示模式开启（拦截/横幅判定）
     */
    public boolean isDemoActive(String tenantId) {
        return !MODE_OFF.equals(mode()) && StringUtils.isNotBlank(tenantId) && demoTenants().contains(tenantId);
    }

    /**
     * 只读模式生效（readonly + 演示租户）
     */
    public boolean isReadonlyActive(String tenantId) {
        return MODE_READONLY.equals(mode()) && StringUtils.isNotBlank(tenantId) && demoTenants().contains(tenantId);
    }

    /**
     * 账号级只读清单（逗号分隔用户名；独立于演示模式始终生效——平台 demo 只读账号用）
     */
    public Set<String> readonlyUsers() {
        String value = configValue(KEY_READONLY_USERS);
        if (StringUtils.isBlank(value)) {
            return Set.of();
        }
        return Arrays.stream(value.split(","))
            .map(String::trim).filter(StringUtils::isNotBlank)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 是否只读账号（用户名在清单即只读，不依赖演示模式开关）
     */
    public boolean isReadonlyUser(String username) {
        return StringUtils.isNotBlank(username) && readonlyUsers().contains(username);
    }

    /**
     * 每日重置时刻（HH:mm；非法回退 04:00）
     */
    public String resetTime() {
        String value = StringUtils.blankToDefault(configValue(KEY_RESET_TIME), "04:00").trim();
        return value.matches("^([01]\\d|2[0-3]):[0-5]\\d$") ? value : "04:00";
    }

    /**
     * 配置变更后清缓存（配置页/测试调用）
     */
    public void evictCache(String key) {
        RedisUtils.deleteObject(CACHE_KEY_PREFIX + key);
    }

    /**
     * 平台级参数读取（直查库 000000 行 + global 缓存 30s；绕过框架按租户隔离的缓存体系）
     */
    private String configValue(String key) {
        String cacheKey = CACHE_KEY_PREFIX + key;
        String cached = RedisUtils.getCacheObject(cacheKey);
        if (cached != null) {
            return cached;
        }
        String value = TenantHelper.ignore(() -> {
            SysConfig row = configMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getTenantId, "000000")
                .eq(SysConfig::getConfigKey, key).last("limit 1"));
            return row == null ? "" : StringUtils.blankToDefault(row.getConfigValue(), "");
        });
        RedisUtils.setCacheObject(cacheKey, value, Duration.ofSeconds(30));
        return value;
    }
}

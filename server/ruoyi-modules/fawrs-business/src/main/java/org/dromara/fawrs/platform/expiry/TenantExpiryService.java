package org.dromara.fawrs.platform.expiry;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.constant.SystemConstants;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.platform.PlatformGuard;
import org.dromara.fawrs.subscription.RenewalModeGuard;
import org.dromara.fawrs.subscription.TenantSubscriptionService;
import org.dromara.fawrs.scope.TenantScope;
import org.dromara.system.domain.SysConfig;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.bo.SysTenantBo;
import org.dromara.system.service.ISysTenantService;
import org.dromara.system.mapper.SysConfigMapper;
import org.dromara.system.mapper.SysTenantMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 租户到期管理（M14.1）：到期前 N 天企业侧横幅提醒 + 定时巡检到期自动停用
 * fawrs.tenant.expiry-remind-days=7 提醒天数（0=关闭）；fawrs.tenant.expiry-auto-disable=1 自动停用
 * 到期登录拦截由框架 SysLoginService.checkTenant 自带（tenant.expired），本服务补提醒与状态巡检
 * 配置读取同 M13 模式：直查库（TenantHelper.ignore）+ global 缓存 30s（sys_config 走租户隔离缓存查不到）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantExpiryService {

    public static final String KEY_REMIND_DAYS = "fawrs.tenant.expiry-remind-days";
    public static final String KEY_AUTO_DISABLE = "fawrs.tenant.expiry-auto-disable";
    public static final String CACHE_KEY_PREFIX = "global:fawrs:tenant:expiry-config:";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final SysConfigMapper configMapper;
    private final SysTenantMapper sysTenantMapper;
    private final ISysTenantService sysTenantService;
    private final RenewalModeGuard renewalModeGuard;
    private final TenantSubscriptionService subscriptionService;

    /**
     * 提醒天数（0=关闭提醒；非法回退 7）
     */
    public int remindDays() {
        String value = StringUtils.blankToDefault(configValue(KEY_REMIND_DAYS), "7").trim();
        try {
            return Math.max(0, Integer.parseInt(value));
        } catch (NumberFormatException e) {
            return 7;
        }
    }

    /**
     * 到期自动停用开关（默认开）
     */
    public boolean autoDisable() {
        return !"0".equals(StringUtils.blankToDefault(configValue(KEY_AUTO_DISABLE), "1").trim());
    }

    /**
     * 企业侧到期信息（workbench 横幅；平台租户/无到期时间返回 remind=false）
     */
    public Map<String, Object> notice(String tenantId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("remind", false);
        if (StringUtils.isBlank(tenantId) || PlatformGuard.PLATFORM_TENANT.equals(tenantId)) {
            return result;
        }
        SysTenant tenant = TenantHelper.ignore(() -> sysTenantMapper.selectOne(new LambdaQueryWrapper<SysTenant>()
            .eq(SysTenant::getTenantId, tenantId).last("limit 1")));
        if (tenant == null || tenant.getExpireTime() == null) {
            return result;
        }
        LocalDate expireDate = tenant.getExpireTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        long daysLeft = expireDate.toEpochDay() - LocalDate.now().toEpochDay();
        boolean expired = new Date().after(tenant.getExpireTime());
        int days = remindDays();
        boolean remind = !expired && days > 0 && daysLeft <= days;
        result.put("remind", remind);
        result.put("expired", expired);
        result.put("daysLeft", Math.max(0, daysLeft));
        result.put("expireTime", expireDate.format(DATE_FMT));
        if (remind) {
            result.put("message", daysLeft == 0
                ? "企业服务今日到期（" + expireDate.format(DATE_FMT) + "），为避免停用请及时联系平台续费"
                : "企业服务将于 " + daysLeft + " 天后到期（" + expireDate.format(DATE_FMT) + "），请及时联系平台续费");
        }
        return result;
    }

    /**
     * 定时巡检（每小时）：超过续费宽限期且仍正常的企业自动停用。
     */
    @Scheduled(fixedDelay = 3600_000, initialDelay = 300_000)
    public void scheduledDisableExpired() {
        if (!autoDisable()) {
            return;
        }
        Date cutoff = Date.from(LocalDateTime.now().minusDays(renewalModeGuard.graceDays())
            .atZone(ZoneId.systemDefault()).toInstant());
        List<SysTenant> expired = TenantHelper.ignore(() -> sysTenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
            .ne(SysTenant::getTenantId, PlatformGuard.PLATFORM_TENANT)
            .eq(SysTenant::getStatus, SystemConstants.NORMAL)
            .isNotNull(SysTenant::getExpireTime)
            .lt(SysTenant::getExpireTime, cutoff)));
        for (SysTenant tenant : expired) {
            // 走框架服务方法：@CacheEvict 清 sys_tenant#30d 缓存（否则登录 checkTenant 读旧缓存 30 天内仍可登录）
            SysTenantBo bo = new SysTenantBo();
            bo.setId(tenant.getId());
            bo.setTenantId(tenant.getTenantId());
            bo.setStatus(SystemConstants.DISABLE);
            int rows = TenantHelper.ignore(() -> sysTenantService.updateTenantStatus(bo));
            if (rows > 0) {
                subscriptionService.markDisabledReason(tenant.getTenantId(), "EXPIRED");
                log.warn("[TENANT-EXPIRY] 租户到期自动停用 tenant={} company={} expireTime={}",
                    tenant.getTenantId(), tenant.getCompanyName(), tenant.getExpireTime());
            }
        }
    }

    /**
     * 平台看板「即将到期」：30 天内到期或已过期且仍正常的企业（到期日升序，前 10）
     */
    public List<Map<String, Object>> expiringTenants(TenantScope scope) {
        if (scope.isEmpty()) {
            return List.of();
        }
        Date limit = Date.from(LocalDateTime.now().plusDays(30).atZone(ZoneId.systemDefault()).toInstant());
        List<SysTenant> tenants = TenantHelper.ignore(() -> sysTenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
            .ne(SysTenant::getTenantId, PlatformGuard.PLATFORM_TENANT)
            .isNotNull(SysTenant::getExpireTime)
            .le(SysTenant::getExpireTime, limit)
            .in(!scope.all(), SysTenant::getTenantId, scope.tenantIds())
            .orderByAsc(SysTenant::getExpireTime)
            .last("limit 10")));
        return tenants.stream().map(tenant -> {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            LocalDate expireDate = tenant.getExpireTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            row.put("tenantId", tenant.getTenantId());
            row.put("companyName", tenant.getCompanyName());
            row.put("expireTime", expireDate.format(DATE_FMT));
            row.put("daysLeft", expireDate.toEpochDay() - LocalDate.now().toEpochDay());
            row.put("expired", new Date().after(tenant.getExpireTime()));
            row.put("status", tenant.getStatus());
            return row;
        }).collect(Collectors.toList());
    }

    /**
     * 配置变更后清缓存（配置页/测试调用）
     */
    public void evictCache(String key) {
        RedisUtils.deleteObject(CACHE_KEY_PREFIX + key);
    }

    /**
     * 平台级参数读取（直查库 000000 行 + global 缓存 30s；同 M13 DemoModeService 模式）
     */
    private String configValue(String key) {
        String cacheKey = CACHE_KEY_PREFIX + key;
        String cached = RedisUtils.getCacheObject(cacheKey);
        if (cached != null) {
            return cached;
        }
        String value = TenantHelper.ignore(() -> {
            SysConfig row = configMapper.selectOne(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getConfigKey, key).last("limit 1"));
            return row == null ? "" : StringUtils.blankToDefault(row.getConfigValue(), "");
        });
        RedisUtils.setCacheObject(cacheKey, value, Duration.ofSeconds(30));
        return value;
    }
}

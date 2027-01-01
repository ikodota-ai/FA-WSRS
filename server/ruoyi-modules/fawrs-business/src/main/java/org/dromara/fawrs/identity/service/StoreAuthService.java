package org.dromara.fawrs.identity.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.constant.CacheConstants;
import org.dromara.common.core.constant.TenantConstants;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.subscription.RenewalModeGuard;
import org.dromara.system.domain.SysUser;
import org.dromara.system.domain.vo.SysTenantVo;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.service.ISysPermissionService;
import org.dromara.system.service.ISysTenantService;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * 门店端认证服务：商家/门店/店员三级登录 + 失败锁定（5 次锁 15 分钟）
 */
@Service
@RequiredArgsConstructor
public class StoreAuthService {

    private static final int MAX_FAIL = 5;
    private static final int LOCK_MINUTES = 15;

    private final MerchantMapper merchantMapper;
    private final StoreMapper storeMapper;
    private final SalespersonMapper salespersonMapper;
    private final GlobalAccountService globalAccountService;
    private final SysUserMapper userMapper;
    private final ISysPermissionService permissionService;
    private final ISysTenantService tenantService;
    private final RedissonClient redissonClient;
    private final RenewalModeGuard renewalModeGuard;

    @Value("${user.password.maxRetryCount:5}")
    private Integer maxRetryCount = 5;
    @Value("${user.password.lockTime:10}")
    private Integer lockTime = 10;

    public StoreLoginUser login(String identity, String code, String staffName, String rawPassword) {
        return switch (identity) {
            case StoreIdentities.MERCHANT -> loginMerchant(code, rawPassword);
            case StoreIdentities.STORE -> loginStore(code, rawPassword);
            case StoreIdentities.STAFF -> loginStaff(code, staffName, rawPassword);
            case StoreIdentities.EMPLOYEE -> loginEmployee(code, rawPassword);
            default -> throw new ServiceException("不支持的登录身份");
        };
    }

    private StoreLoginUser loginEmployee(String username, String rawPassword) {
        String tenantId = globalAccountService.resolveTenantByUsername(username);
        if (TenantConstants.DEFAULT_TENANT_ID.equals(tenantId)) {
            throw new ServiceException("平台账号不能登录企业作业端");
        }
        return TenantHelper.dynamic(tenantId, () -> {
            SysTenantVo tenant = tenantService.queryByTenantId(tenantId);
            if (tenant == null || !"0".equals(tenant.getStatus())) {
                throw new ServiceException("企业不存在或已停用");
            }
            if (tenant.getExpireTime() != null && tenant.getExpireTime().before(new Date())) {
                throw new ServiceException("企业服务已到期，请联系平台");
            }
            SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUserName, username).last("limit 1"));
            if (user == null) {
                throw new ServiceException("企业子账号不存在");
            }
            if (!"0".equals(user.getStatus())) {
                throw new ServiceException("企业子账号已停用");
            }
            checkEmployeePassword(username, rawPassword, user.getPassword());

            StoreLoginUser login = baseUser(tenantId, user.getUserId(), StoreIdentities.EMPLOYEE);
            login.setUserType("sys_user_employee");
            login.setUsername(user.getUserName());
            login.setNickname(user.getNickName());
            login.setDisplayName(user.getNickName());
            login.setDeptId(user.getDeptId());
            login.setMenuPermission(permissionService.getMenuPermission(user.getUserId()));
            login.setRolePermission(permissionService.getRolePermission(user.getUserId()));
            return login;
        });
    }

    private void checkEmployeePassword(String username, String rawPassword, String encodedPassword) {
        String errorKey = CacheConstants.PWD_ERR_CNT_KEY + username;
        int retryLimit = maxRetryCount == null ? 5 : maxRetryCount;
        int lockMinutes = lockTime == null ? 10 : lockTime;
        RBucket<Integer> retryBucket = redissonClient.getBucket(errorKey);
        Integer cachedErrors = retryBucket.get();
        int errors = cachedErrors == null ? 0 : cachedErrors;
        if (errors >= retryLimit) {
            throw new ServiceException("密码连续错误次数过多，账号已锁定，请 " + lockMinutes + " 分钟后再试");
        }
        if (!BCrypt.checkpw(rawPassword, encodedPassword)) {
            errors++;
            retryBucket.set(errors, Duration.ofMinutes(lockMinutes));
            if (errors >= retryLimit) {
                throw new ServiceException("密码连续错误次数过多，账号已锁定，请 " + lockMinutes + " 分钟后再试");
            }
            throw new ServiceException("密码错误，还可尝试 " + (retryLimit - errors) + " 次");
        }
        retryBucket.delete();
    }

    private StoreLoginUser loginMerchant(String code, String rawPassword) {
        Merchant merchant = TenantHelper.ignore(() -> merchantMapper.selectOne(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getUsername, code)
                .or(wrapper -> wrapper.isNull(Merchant::getUsername).eq(Merchant::getCode, code))
                .last("limit 1")));
        if (merchant == null) {
            throw new ServiceException("商家账号不存在");
        }
        checkStatus(merchant.getStatus(), "商家");
        checkLocked(merchant.getFailedAttempts(), merchant.getLockedUntil());
        if (!BCrypt.checkpw(rawPassword, merchant.getPassword())) {
            onFail(merchant.getId(), merchant.getFailedAttempts(), "merchant");
            throw new ServiceException("密码错误");
        }
        resetFail(merchant.getId(), "merchant");

        StoreLoginUser user = baseUser(merchant.getTenantId(), merchant.getId(), StoreIdentities.MERCHANT);
        user.setMerchantId(merchant.getId());
        user.setDisplayName(merchant.getName());
        return user;
    }

    private StoreLoginUser loginStore(String code, String rawPassword) {
        Store store = TenantHelper.ignore(() -> storeMapper.selectOne(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Store>()
                .eq(Store::getCode, code).eq(Store::getOrgType, Store.ORG_STORE)));
        if (store == null) {
            throw new ServiceException("门店编码不存在");
        }
        checkStatus(store.getStatus(), "门店");
        checkLocked(store.getFailedAttempts(), store.getLockedUntil());
        if (!BCrypt.checkpw(rawPassword, store.getPassword())) {
            onFail(store.getId(), store.getFailedAttempts(), "store");
            throw new ServiceException("密码错误");
        }
        resetFail(store.getId(), "store");

        StoreLoginUser user = baseUser(store.getTenantId(), store.getId(), StoreIdentities.STORE);
        user.setMerchantId(store.getMerchantId());
        fillStore(user, store);
        user.setDisplayName(store.getName());
        return user;
    }

    private StoreLoginUser loginStaff(String storeCode, String staffName, String rawPassword) {
        if (StringUtils.isBlank(staffName)) {
            throw new ServiceException("请选择店员");
        }
        Store store = TenantHelper.ignore(() -> storeMapper.selectOne(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Store>()
                .eq(Store::getCode, storeCode).eq(Store::getOrgType, Store.ORG_STORE)));
        if (store == null) {
            throw new ServiceException("门店编码不存在");
        }
        checkStatus(store.getStatus(), "门店");
        final Long storeId = store.getId();
        Salesperson staff = TenantHelper.ignore(() -> salespersonMapper.selectOne(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Salesperson>()
                .eq(Salesperson::getStoreId, storeId).eq(Salesperson::getName, staffName)));
        if (staff == null || StringUtils.isBlank(staff.getPassword())) {
            throw new ServiceException("店员不存在或未设置登录密码");
        }
        checkStatus(staff.getStatus(), "店员");
        checkLocked(staff.getFailedAttempts(), staff.getLockedUntil());
        if (!BCrypt.checkpw(rawPassword, staff.getPassword())) {
            onFail(staff.getId(), staff.getFailedAttempts(), "staff");
            throw new ServiceException("密码错误");
        }
        resetFail(staff.getId(), "staff");

        StoreLoginUser user = baseUser(store.getTenantId(), staff.getId(), StoreIdentities.STAFF);
        user.setMerchantId(store.getMerchantId());
        fillStore(user, store);
        user.setSalespersonId(staff.getId());
        user.setDisplayName(staff.getName());
        return user;
    }

    private StoreLoginUser baseUser(String tenantId, Long userId, String identity) {
        renewalModeGuard.assertStoreAccess(tenantId);
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId(tenantId);
        user.setUserId(userId);
        user.setUserType(identity);
        user.setIdentity(identity);
        user.setUsername(identity + ":" + userId);
        return user;
    }

    private void fillStore(StoreLoginUser user, Store store) {
        user.setStoreId(store.getId());
        user.setStoreCode(store.getCode());
        user.setStoreName(store.getName());
    }

    private void checkStatus(String status, String what) {
        if (!"0".equals(status)) {
            throw new ServiceException(what + "已停用，请联系批发商");
        }
    }

    private void checkLocked(Integer failedAttempts, LocalDateTime lockedUntil) {
        if (lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now())) {
            throw new ServiceException("密码连续错误次数过多，已锁定至 " + lockedUntil.toLocalTime().withNano(0) + "，请稍后再试");
        }
    }

    private void onFail(Long id, Integer failedAttempts, String type) {
        int fails = (failedAttempts == null ? 0 : failedAttempts) + 1;
        LocalDateTime lockedUntil = fails >= MAX_FAIL ? LocalDateTime.now().plusMinutes(LOCK_MINUTES) : null;
        int newFails = fails >= MAX_FAIL ? 0 : fails;
        updateFail(id, type, newFails, lockedUntil);
    }

    private void resetFail(Long id, String type) {
        updateFail(id, type, 0, null);
    }

    private void updateFail(Long id, String type, int fails, LocalDateTime lockedUntil) {
        TenantHelper.ignore(() -> {
            switch (type) {
                case "merchant" -> {
                    Merchant m = new Merchant();
                    m.setId(id);
                    m.setFailedAttempts(fails);
                    m.setLockedUntil(lockedUntil);
                    merchantMapper.updateById(m);
                }
                case "store" -> {
                    Store s = new Store();
                    s.setId(id);
                    s.setFailedAttempts(fails);
                    s.setLockedUntil(lockedUntil);
                    storeMapper.updateById(s);
                }
                case "staff" -> {
                    Salesperson sp = new Salesperson();
                    sp.setId(id);
                    sp.setFailedAttempts(fails);
                    sp.setLockedUntil(lockedUntil);
                    salespersonMapper.updateById(sp);
                }
            }
        });
    }
}

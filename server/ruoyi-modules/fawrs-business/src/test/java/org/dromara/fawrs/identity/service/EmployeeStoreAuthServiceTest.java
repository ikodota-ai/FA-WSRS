package org.dromara.fawrs.identity.service;

import cn.hutool.crypto.digest.BCrypt;
import org.dromara.common.core.constant.CacheConstants;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.subscription.RenewalModeGuard;
import org.dromara.system.domain.SysUser;
import org.dromara.system.domain.vo.SysTenantVo;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.service.ISysPermissionService;
import org.dromara.system.service.ISysTenantService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Tag("dev")
class EmployeeStoreAuthServiceTest {

    private static final String TENANT = "952446";
    private static final String USERNAME = "ck01@952446";

    @Mock private MerchantMapper merchantMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private SalespersonMapper salespersonMapper;
    @Mock private GlobalAccountService globalAccountService;
    @Mock private SysUserMapper userMapper;
    @Mock private ISysPermissionService permissionService;
    @Mock private ISysTenantService tenantService;
    @Mock private RedissonClient redissonClient;
    @Mock private RBucket<Integer> retryBucket;
    @Mock private RenewalModeGuard renewalModeGuard;

    @InjectMocks private StoreAuthService authService;

    @Test
    void logsInEnterpriseEmployeeWithSystemUserTypeAndPermissions() {
        SysUser user = employee("0");
        when(globalAccountService.resolveTenantByUsername(USERNAME)).thenReturn(TENANT);
        when(tenantService.queryByTenantId(TENANT)).thenReturn(tenant("0"));
        when(userMapper.selectOne(any())).thenReturn(user);
        when(permissionService.getMenuPermission(90123L)).thenReturn(Set.of("fawrs:warehouse:ship"));
        when(permissionService.getRolePermission(90123L)).thenReturn(Set.of("warehouse"));

        when(redissonClient.<Integer>getBucket(CacheConstants.PWD_ERR_CNT_KEY + USERNAME)).thenReturn(retryBucket);
        when(retryBucket.get()).thenReturn(0);

        try (MockedStatic<TenantHelper> tenantHelper = mockStatic(TenantHelper.class)) {
            runTenantDynamic(tenantHelper);

            StoreLoginUser login = authService.login("employee", USERNAME, null, "123456");

            assertEquals("employee", login.getIdentity());
            assertEquals(90123L, login.getUserId());
            assertEquals("仓管甲", login.getDisplayName());
            assertEquals("sys_user_employee", login.getUserType());
            assertEquals(TENANT, login.getTenantId());
            assertTrue(login.getMenuPermission().contains("fawrs:warehouse:ship"));
            org.mockito.Mockito.verify(retryBucket).delete();
        }
    }

    @Test
    void rejectsDisabledEmployee() {
        when(globalAccountService.resolveTenantByUsername(USERNAME)).thenReturn(TENANT);
        when(tenantService.queryByTenantId(TENANT)).thenReturn(tenant("0"));
        when(userMapper.selectOne(any())).thenReturn(employee("1"));

        try (MockedStatic<TenantHelper> tenantHelper = mockStatic(TenantHelper.class)) {
            runTenantDynamic(tenantHelper);
            ServiceException error = assertThrows(ServiceException.class,
                () -> authService.login("employee", USERNAME, null, "123456"));
            assertTrue(error.getMessage().contains("停用"));
        }
    }

    @Test
    void rejectsEmployeeWhenPasswordRetryLimitReached() {
        when(globalAccountService.resolveTenantByUsername(USERNAME)).thenReturn(TENANT);
        when(tenantService.queryByTenantId(TENANT)).thenReturn(tenant("0"));
        when(userMapper.selectOne(any())).thenReturn(employee("0"));

        when(redissonClient.<Integer>getBucket(CacheConstants.PWD_ERR_CNT_KEY + USERNAME)).thenReturn(retryBucket);
        when(retryBucket.get()).thenReturn(5);

        try (MockedStatic<TenantHelper> tenantHelper = mockStatic(TenantHelper.class)) {
            runTenantDynamic(tenantHelper);

            ServiceException error = assertThrows(ServiceException.class,
                () -> authService.login("employee", USERNAME, null, "123456"));
            assertTrue(error.getMessage().contains("锁定"));
        }
    }

    private void runTenantDynamic(MockedStatic<TenantHelper> tenantHelper) {
        tenantHelper.when(() -> TenantHelper.dynamic(eq(TENANT), any(Supplier.class)))
            .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
    }

    private SysUser employee(String status) {
        SysUser user = new SysUser();
        user.setUserId(90123L);
        user.setTenantId(TENANT);
        user.setUserName(USERNAME);
        user.setNickName("仓管甲");
        user.setDeptId(9001L);
        user.setStatus(status);
        user.setPassword(BCrypt.hashpw("123456"));
        return user;
    }

    private SysTenantVo tenant(String status) {
        SysTenantVo tenant = new SysTenantVo();
        tenant.setTenantId(TENANT);
        tenant.setStatus(status);
        return tenant;
    }
}

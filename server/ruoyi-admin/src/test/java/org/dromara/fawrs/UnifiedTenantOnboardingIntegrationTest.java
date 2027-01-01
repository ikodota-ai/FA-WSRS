package org.dromara.fawrs;

import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.platform.PlatformTenantService;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.fawrs.scope.TenantScope;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.bo.SysTenantBo;
import org.dromara.system.mapper.SysTenantMapper;
import org.dromara.system.service.ISysTenantService;
import org.dromara.system.service.TenantCreatedHook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
@Transactional
class UnifiedTenantOnboardingIntegrationTest {

    @Autowired
    private ISysTenantService tenantService;
    @Autowired
    private PlatformTenantService platformTenantService;
    @Autowired
    private SysTenantMapper tenantMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private List<TenantCreatedHook> createdHooks;

    @MockitoBean
    private PlatformScopeService platformScopeService;

    private SysTenantBo newBo(String prefix, String mode) {
        SysTenantBo bo = new SysTenantBo();
        String nonce = Long.toString(System.nanoTime());
        bo.setCompanyName("统一" + prefix + nonce.substring(nonce.length() - 5));
        bo.setContactUserName("测试联系人");
        bo.setContactPhone("13800000000");
        bo.setUsername(prefix);
        bo.setPassword("123456");
        bo.setPackageId(900001L);
        bo.setBillingMode(mode);
        bo.setTrialDays(15);
        return bo;
    }

    private String createNatively(SysTenantBo bo) {
        TenantHelper.ignore(() -> tenantService.insertByBo(bo));
        SysTenant tenant = tenantMapper.selectById(bo.getId());
        return tenant.getTenantId();
    }

    private Map<String, Object> row(String sql, String tenantId) {
        return jdbcTemplate.queryForMap(sql, tenantId);
    }

    private void assertCommonInitialized(String tenantId, String prefix, String mode) {
        Map<String, Object> tenant = row(
            "select account_count from sys_tenant where tenant_id=?", tenantId);
        assertEquals(-1L, ((Number) tenant.get("account_count")).longValue());

        String admin = jdbcTemplate.queryForObject(
            "select user_name from sys_user where tenant_id=? order by user_id limit 1",
            String.class, tenantId);
        assertEquals(prefix + "@" + tenantId, admin);

        Long roles = jdbcTemplate.queryForObject(
            "select count(*) from sys_role where tenant_id=? and role_key in ('ops','finance','agent','warehouse')",
            Long.class, tenantId);
        assertEquals(4L, roles);

        Map<String, Object> config = row(
            "select billing_mode,trial_used from tenant_billing_config where tenant_id=?", tenantId);
        assertEquals(mode, config.get("billing_mode"));
        assertEquals("1", config.get("trial_used"));
    }

    @Test
    @DisplayName("原生新增企业与重复初始化：管理员后缀、默认角色、15天试用和试用记录均幂等")
    void nativeTenantGetsSameOnboardingAndTrialOnlyOnce() {
        SysTenantBo bo = newBo("nativeboss", "PERIOD");
        String tenantId = createNatively(bo);
        assertCommonInitialized(tenantId, "nativeboss", "PERIOD");

        Timestamp expire = jdbcTemplate.queryForObject(
            "select expire_time from sys_tenant where tenant_id=?", Timestamp.class, tenantId);
        assertNotNull(expire);
        assertTrue(expire.toLocalDateTime().isAfter(LocalDateTime.now().plusDays(14)));
        assertTrue(expire.toLocalDateTime().isBefore(LocalDateTime.now().plusDays(16)));
        assertEquals(1L, jdbcTemplate.queryForObject(
            "select count(*) from tenant_renewal_record where tenant_id=? and change_type='TRIAL'",
            Long.class, tenantId));
        assertEquals(0L, jdbcTemplate.queryForObject(
            "select count(*) from tenant_account where tenant_id=?", Long.class, tenantId));

        SysTenant tenant = tenantMapper.selectById(bo.getId());
        for (TenantCreatedHook hook : createdHooks) {
            hook.afterCreated(bo, tenant);
        }
        assertEquals(1L, jdbcTemplate.queryForObject(
            "select count(*) from tenant_renewal_record where tenant_id=? and change_type='TRIAL'",
            Long.class, tenantId));
        assertEquals(4L, jdbcTemplate.queryForObject(
            "select count(*) from sys_role where tenant_id=? and role_key in ('ops','finance','agent','warehouse')",
            Long.class, tenantId));
    }

    @Test
    @DisplayName("平台按件开户：复用统一初始化并创建件数账户，不写试用期限")
    void platformItemTenantCreatesBillingAccountOnlyForItem() {
        when(platformScopeService.current()).thenReturn(TenantScope.unrestricted());
        SysTenantBo bo = newBo("itemboss", "ITEM");
        Map<String, Object> result = platformTenantService.openTenant(bo);
        String tenantId = (String) result.get("tenantId");

        assertCommonInitialized(tenantId, "itemboss", "ITEM");
        assertEquals(1L, jdbcTemplate.queryForObject(
            "select count(*) from tenant_account where tenant_id=?", Long.class, tenantId));
        assertEquals(0L, jdbcTemplate.queryForObject(
            "select count(*) from tenant_renewal_record where tenant_id=? and change_type='TRIAL'",
            Long.class, tenantId));
        assertNull(jdbcTemplate.queryForObject(
            "select expire_time from sys_tenant where tenant_id=?", Timestamp.class, tenantId));
    }
}

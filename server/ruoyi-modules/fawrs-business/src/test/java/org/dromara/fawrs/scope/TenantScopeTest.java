package org.dromara.fawrs.scope;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 平台子账号数据范围（TenantScope）语义单元测试：空集≠全部、企业可见性、开户配额
 */
@Tag("dev")
class TenantScopeTest {

    @Test
    @DisplayName("全量：任意企业可见，配额永不触发")
    void unrestricted() {
        TenantScope scope = TenantScope.unrestricted();
        assertTrue(scope.all());
        assertFalse(scope.isEmpty());
        assertTrue(scope.tenantVisible("100001"));
        assertTrue(scope.tenantVisible("999999"));
        assertFalse(scope.quotaReached(), "全量角色不受配额限制");
    }

    @Test
    @DisplayName("空集：看不到任何企业（空≠全部），但配额>0时可开第一户")
    void empty() {
        TenantScope scope = TenantScope.of(Set.of(), 2);
        assertFalse(scope.all());
        assertTrue(scope.isEmpty());
        assertFalse(scope.tenantVisible("100001"));
        assertFalse(scope.quotaReached(), "0/2 未达配额上限");
    }

    @Test
    @DisplayName("空集+配额0：不可开任何户（缺省安全方向）")
    void emptyZeroQuota() {
        TenantScope scope = TenantScope.of(Set.of(), 0);
        assertTrue(scope.isEmpty());
        assertTrue(scope.quotaReached(), "0/0 配额已满");
    }

    @Test
    @DisplayName("授权企业可见性：授权集内可见，集外不可见")
    void scoped() {
        TenantScope scope = TenantScope.of(Set.of("100001", "100002"), 5);
        assertFalse(scope.isEmpty());
        assertTrue(scope.tenantVisible("100001"));
        assertTrue(scope.tenantVisible("100002"));
        assertFalse(scope.tenantVisible("100003"));
        assertFalse(scope.tenantVisible(null));
        assertFalse(scope.quotaReached(), "2/5 未达上限");
    }

    @Test
    @DisplayName("配额边界：名下企业数达上限即拦截；-1 不限")
    void quotaBoundary() {
        TenantScope full = TenantScope.of(Set.of("100001", "100002"), 2);
        assertTrue(full.quotaReached(), "2/2 配额已满");
        TenantScope over = TenantScope.of(Set.of("100001", "100002", "100003"), 2);
        assertTrue(over.quotaReached(), "3/2 超配同样拦截");
        TenantScope noLimit = TenantScope.of(Set.of("100001"), -1);
        assertFalse(noLimit.quotaReached(), "-1 不限配额");
        assertEquals(-1, noLimit.quota());
    }
}

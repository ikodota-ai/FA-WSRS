package org.dromara.fawrs.scope;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 子账号数据范围（UserScope）语义单元测试：空集≠全部、可见性并集、SQL 片段生成
 */
@Tag("dev")
class UserScopeTest {

    private final UserScopeService service = new UserScopeService(null, null, null, null);

    @Test
    @DisplayName("全量：任意商家/门店可见，SQL=1=1")
    void unrestricted() {
        UserScope scope = UserScope.unrestricted();
        assertTrue(scope.all());
        assertFalse(scope.isEmpty());
        assertTrue(scope.merchantVisible(1L));
        assertTrue(scope.storeVisible(1L, 1L));
        assertEquals("1 = 1", service.storeScopeSql(scope, "merchant_id", "store_id"));
    }

    @Test
    @DisplayName("空集：什么都看不到（空≠全部），SQL=1=0")
    void empty() {
        UserScope scope = UserScope.of(Set.of(), Set.of(), Set.of());
        assertFalse(scope.all());
        assertTrue(scope.isEmpty());
        assertFalse(scope.merchantVisible(1L));
        assertFalse(scope.storeVisible(1L, 1L));
        assertEquals("1 = 0", service.storeScopeSql(scope, "merchant_id", "store_id"));
    }

    @Test
    @DisplayName("商家级授权：授权商家全量可见，其他不可见")
    void merchantLevel() {
        UserScope scope = UserScope.of(Set.of(1L), Set.of(), Set.of(1L));
        assertFalse(scope.isEmpty());
        assertTrue(scope.merchantVisible(1L));
        assertFalse(scope.merchantVisible(2L));
        assertTrue(scope.storeVisible(1L, 99L), "授权商家下任意门店可见");
        assertFalse(scope.storeVisible(2L, 98L));
        assertEquals("(merchant_id in (1))", service.storeScopeSql(scope, "merchant_id", "store_id"));
    }

    @Test
    @DisplayName("门店级授权：仅授权门店可见，所属商家在商家列表可见但其他门店不可见")
    void storeLevel() {
        // store 7 属于 merchant 2（visibleMerchantIds 由服务层推导后传入）
        UserScope scope = UserScope.of(Set.of(), Set.of(7L), Set.of(2L));
        assertTrue(scope.merchantVisible(2L), "授权门店所属商家在商家列表可见");
        assertTrue(scope.storeVisible(2L, 7L), "授权门店可见");
        assertFalse(scope.storeVisible(2L, 8L), "同商家其他门店不可见");
        assertFalse(scope.storeVisible(3L, 9L));
        assertEquals("(store_id in (7))", service.storeScopeSql(scope, "merchant_id", "store_id"));
    }

    @Test
    @DisplayName("混合授权：商家并集语义，SQL 双条件 OR")
    void mixed() {
        UserScope scope = UserScope.of(Set.of(1L), Set.of(7L), Set.of(1L, 2L));
        assertTrue(scope.storeVisible(1L, 88L));
        assertTrue(scope.storeVisible(2L, 7L));
        assertFalse(scope.storeVisible(2L, 8L));
        String sql = service.storeScopeSql(scope, "merchant_id", "store_id");
        assertTrue(sql.contains("merchant_id in (1)") && sql.contains("or") && sql.contains("store_id in (7)"), sql);
    }
}

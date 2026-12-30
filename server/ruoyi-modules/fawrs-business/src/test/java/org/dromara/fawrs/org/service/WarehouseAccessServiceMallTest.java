package org.dromara.fawrs.org.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WarehouseAccessServiceMallTest {

    @Mock private UserScopeService userScopeService;
    @Mock private StoreMapper storeMapper;
    @InjectMocks private WarehouseAccessService accessService;

    @Test
    void mallOrderUsesActualShipmentWarehouse() {
        StoreLoginUser user = employee();
        SaleOrder order = order("MALL", 10L, 91L);
        when(userScopeService.of(1L)).thenReturn(UserScope.unrestricted());
        when(storeMapper.selectById(91L)).thenReturn(warehouse(91L));

        assertDoesNotThrow(() -> accessService.requireOrderWarehouse(user, order, 91L));
        assertThrows(ServiceException.class,
            () -> accessService.requireOrderWarehouse(user, order, 92L));
    }

    @Test
    void legacyWarehouseOrderStillUsesStoreId() {
        StoreLoginUser user = employee();
        SaleOrder order = order("WAREHOUSE", 91L, null);
        when(userScopeService.of(1L)).thenReturn(UserScope.unrestricted());
        when(storeMapper.selectById(91L)).thenReturn(warehouse(91L));

        assertDoesNotThrow(() -> accessService.requireOrderWarehouse(user, order, null));
    }

    @Test
    void canViewMallOrderOnlyForGrantedWarehouse() {
        StoreLoginUser user = employee();
        SaleOrder order = order("MALL", 10L, 91L);
        when(userScopeService.of(1L)).thenReturn(UserScope.unrestricted());
        assertTrue(accessService.canViewOrder(user, order));

        when(userScopeService.of(1L)).thenReturn(UserScope.of(java.util.Set.of(),
            java.util.Set.of(92L), java.util.Set.of()));
        assertFalse(accessService.canViewOrder(user, order));
    }

    private StoreLoginUser employee() {
        StoreLoginUser user = new StoreLoginUser();
        user.setIdentity("employee");
        user.setUserId(1L);
        user.setTenantId("952446");
        return user;
    }

    private SaleOrder order(String channel, Long storeId, Long warehouseId) {
        SaleOrder order = new SaleOrder();
        order.setTenantId("952446");
        order.setBusinessChannel(channel);
        order.setStoreId(storeId);
        order.setWarehouseId(warehouseId);
        return order;
    }

    private Store warehouse(Long id) {
        Store store = new Store();
        store.setId(id);
        store.setTenantId("952446");
        store.setOrgType("WAREHOUSE");
        store.setStatus("0");
        return store;
    }
}

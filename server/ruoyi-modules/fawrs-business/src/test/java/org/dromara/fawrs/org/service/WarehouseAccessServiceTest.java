package org.dromara.fawrs.org.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WarehouseAccessServiceTest {

    @Mock private UserScopeService userScopeService;
    @Mock private StoreMapper storeMapper;
    @InjectMocks private WarehouseAccessService accessService;

    @Test
    void allowsOnlyExplicitlyGrantedWarehouse() {
        StoreLoginUser user = employee();
        when(userScopeService.of(90123L)).thenReturn(
            UserScope.of(Set.of(20L), Set.of(31L), Set.of(20L)));
        when(storeMapper.selectById(31L)).thenReturn(warehouse(31L, "952446", "WAREHOUSE", "0"));

        assertDoesNotThrow(() -> accessService.requireWarehouse(user, 31L));
        assertThrows(ServiceException.class, () -> accessService.requireWarehouse(user, 32L));
    }

    @Test
    void merchantGrantDoesNotGrantWarehouseAccess() {
        StoreLoginUser user = employee();
        when(userScopeService.of(90123L)).thenReturn(
            UserScope.of(Set.of(20L), Set.of(), Set.of(20L)));

        assertThrows(ServiceException.class, () -> accessService.requireWarehouse(user, 31L));
    }

    @Test
    void allDataScopeCanAccessEveryActiveWarehouseInTenant() {
        StoreLoginUser user = employee();
        when(userScopeService.of(90123L)).thenReturn(UserScope.unrestricted());
        when(storeMapper.selectById(31L)).thenReturn(warehouse(31L, "952446", "WAREHOUSE", "0"));

        assertDoesNotThrow(() -> accessService.requireWarehouse(user, 31L));
    }

    @Test
    void rejectsCrossTenantStoreAndDisabledWarehouse() {
        StoreLoginUser user = employee();
        when(userScopeService.of(90123L)).thenReturn(UserScope.unrestricted());
        when(storeMapper.selectById(31L)).thenReturn(warehouse(31L, "other", "WAREHOUSE", "0"));
        when(storeMapper.selectById(32L)).thenReturn(warehouse(32L, "952446", "WAREHOUSE", "1"));
        when(storeMapper.selectById(33L)).thenReturn(warehouse(33L, "952446", "STORE", "0"));

        assertThrows(ServiceException.class, () -> accessService.requireWarehouse(user, 31L));
        assertThrows(ServiceException.class, () -> accessService.requireWarehouse(user, 32L));
        assertThrows(ServiceException.class, () -> accessService.requireWarehouse(user, 33L));
    }

    private StoreLoginUser employee() {
        StoreLoginUser user = new StoreLoginUser();
        user.setIdentity("employee");
        user.setUserId(90123L);
        user.setTenantId("952446");
        return user;
    }

    private Store warehouse(Long id, String tenantId, String orgType, String status) {
        Store store = new Store();
        store.setId(id);
        store.setTenantId(tenantId);
        store.setOrgType(orgType);
        store.setStatus(status);
        return store;
    }
}

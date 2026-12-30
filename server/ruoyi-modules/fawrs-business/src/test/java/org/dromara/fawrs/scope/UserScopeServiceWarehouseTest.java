package org.dromara.fawrs.scope;

import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.domain.UserStoreScope;
import org.dromara.fawrs.scope.mapper.UserMerchantScopeMapper;
import org.dromara.fawrs.scope.mapper.UserStoreScopeMapper;
import org.dromara.system.mapper.SysRoleMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class UserScopeServiceWarehouseTest {

    @Mock private UserMerchantScopeMapper merchantScopeMapper;
    @Mock private UserStoreScopeMapper storeScopeMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private SysRoleMapper roleMapper;
    @InjectMocks private UserScopeService scopeService;

    @Test
    void derivesMerchantIdsOnlyFromStoresThatActuallyHaveMerchants() {
        when(roleMapper.selectRolesByUserId(90123L)).thenReturn(List.of());
        when(merchantScopeMapper.selectList(any())).thenReturn(List.of());
        UserStoreScope grant = new UserStoreScope();
        grant.setStoreId(31L);
        when(storeScopeMapper.selectList(any())).thenReturn(List.of(grant));

        Store warehouse = new Store();
        warehouse.setId(31L);
        warehouse.setMerchantId(null);
        Store store = new Store();
        store.setId(32L);
        store.setMerchantId(20L);
        when(storeMapper.selectList(any())).thenReturn(List.of(warehouse, store));

        UserScope scope = scopeService.of(90123L);

        assertTrue(scope.storeIds().contains(31L));
        assertFalse(scope.visibleMerchantIds().contains(null));
        assertTrue(scope.visibleMerchantIds().contains(20L));
    }
}

package org.dromara.fawrs.org.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@Tag("dev")
class WarehouseServiceTest {

    private static final String TENANT = "952446";
    private static final Long USER_ID = 90123L;

    @Mock private StoreMapper storeMapper;
    @Mock private UserScopeService userScopeService;
    @InjectMocks private WarehouseService warehouseService;

    @Test
    void createsWarehouseWithoutMerchantPasswordOrDefaultSalespersonAndGrantsCreator() {
        when(userScopeService.current()).thenReturn(UserScope.of(Set.of(), Set.of(), Set.of()));
        when(storeMapper.selectCount(any())).thenReturn(0L);
        when(storeMapper.insert(any(Store.class))).thenAnswer(invocation -> {
            Store saved = invocation.getArgument(0);
            saved.setId(31L);
            return 1;
        });

        try (MockedStatic<LoginHelper> login = mockStatic(LoginHelper.class)) {
            login.when(LoginHelper::getTenantId).thenReturn(TENANT);
            login.when(LoginHelper::getUserId).thenReturn(USER_ID);

            warehouseService.create(validWarehouse());
        }

        ArgumentCaptor<Store> captor = ArgumentCaptor.forClass(Store.class);
        verify(storeMapper).insert(captor.capture());
        Store saved = captor.getValue();
        assertEquals("WAREHOUSE", saved.getOrgType());
        assertEquals(TENANT, saved.getTenantId());
        assertNull(saved.getMerchantId());
        assertNull(saved.getPassword());
        assertNull(saved.getAccountSalespersonId());
        verify(userScopeService).grantStore(USER_ID, 31L);
    }

    @Test
    void editCannotOverrideMerchantPasswordOrgTypeOrSalesperson() {
        Store existing = validWarehouse();
        existing.setId(31L);
        existing.setTenantId(TENANT);
        existing.setOrgType(Store.ORG_WAREHOUSE);
        when(storeMapper.selectById(31L)).thenReturn(existing);
        when(userScopeService.current()).thenReturn(UserScope.unrestricted());

        Store input = validWarehouse();
        input.setId(31L);
        input.setMerchantId(999L);
        input.setPassword("hacked");
        input.setOrgType("STORE");
        input.setAccountSalespersonId(88L);

        warehouseService.update(input);

        ArgumentCaptor<Store> captor = ArgumentCaptor.forClass(Store.class);
        verify(storeMapper).updateById(captor.capture());
        Store update = captor.getValue();
        assertEquals("WAREHOUSE", update.getOrgType());
        assertNull(update.getMerchantId());
        assertNull(update.getPassword());
        assertNull(update.getAccountSalespersonId());
    }

    @Test
    void rejectsBlankCodeAndDuplicateGlobalCode() {
        Store blank = validWarehouse();
        blank.setCode(" ");
        assertThrows(ServiceException.class, () -> warehouseService.create(blank));

        when(storeMapper.selectCount(any())).thenReturn(1L);
        assertThrows(ServiceException.class, () -> warehouseService.create(validWarehouse()));
    }

    private Store validWarehouse() {
        Store store = new Store();
        store.setCode("WH001");
        store.setName("华东仓");
        store.setMerchantId(20L);
        store.setPassword("should-not-persist");
        store.setAccountSalespersonId(12L);
        return store;
    }
}

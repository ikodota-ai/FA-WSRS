package org.dromara.fawrs.org.controller;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.SalespersonService;
import org.dromara.fawrs.org.service.SalespersonWecomService;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrBody;
import org.dromara.fawrs.qrcode.service.WeworkStaffMappingService;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SalespersonControllerWecomTest {

    private static final Long STORE_ID = 10L;
    private static final Long MERCHANT_ID = 20L;
    private static final Long SALESPERSON_ID = 30L;

    @Mock
    private SalespersonService salespersonService;
    @Mock
    private SalespersonWecomService salespersonWecomService;
    @Mock
    private UserScopeService userScopeService;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private WeworkStaffMappingService staffMappingService;

    private SalespersonController controller;

    @BeforeEach
    void setUp() {
        controller = new SalespersonController(salespersonService, salespersonWecomService,
            userScopeService, storeMapper, staffMappingService);
    }

    @Test
    void memberSyncStopsWhenStoreIsNotVisible() {
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        when(userScopeService.current()).thenReturn(UserScope.unrestricted());
        doThrow(new ServiceException("无权访问该门店")).when(userScopeService)
            .checkStoreVisible(any(), eq(MERCHANT_ID), eq(STORE_ID));

        assertThrows(ServiceException.class, () -> controller.syncWecomMembers(STORE_ID));
        verifyNoInteractions(staffMappingService);
    }

    @Test
    void qrGenerationChecksSalespersonBelongsToPathStoreBeforeWecomCall() {
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        when(userScopeService.current()).thenReturn(UserScope.unrestricted());
        doThrow(new ServiceException("店员不存在或不属于当前门店")).when(salespersonWecomService)
            .requireBelonging(any(), eq(SALESPERSON_ID), eq(STORE_ID));

        assertThrows(ServiceException.class, () ->
            controller.generateStaffQr(STORE_ID, SALESPERSON_ID, new QrBody(true)));
        verifyNoInteractions(staffMappingService);
    }

    private Store store() {
        Store store = new Store();
        store.setId(STORE_ID);
        store.setMerchantId(MERCHANT_ID);
        store.setName("测试门店");
        return store;
    }
}

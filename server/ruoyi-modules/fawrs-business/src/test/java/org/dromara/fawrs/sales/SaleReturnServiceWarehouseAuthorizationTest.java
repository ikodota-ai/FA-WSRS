package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.sales.service.SaleReturnService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SaleReturnServiceWarehouseAuthorizationTest {

    @Mock private SaleOrderMapper saleOrderMapper;
    @Mock private SaleReturnOrderMapper saleReturnOrderMapper;
    @Mock private WarehouseAccessService warehouseAccess;
    @InjectMocks private SaleReturnService saleReturnService;

    @Test
    void employeeCannotBypassWarehouseScope() {
        StoreLoginUser user = new StoreLoginUser();
        user.setIdentity(StoreIdentities.EMPLOYEE);
        user.setStoreId(null);
        SaleOrder order = new SaleOrder();
        order.setId(77L);
        order.setStoreId(31L);
        when(saleOrderMapper.selectById(77L)).thenReturn(order);
        doThrow(new ServiceException("无权操作该仓库", 403))
            .when(warehouseAccess).requireOrderWarehouse(eq(user), eq(order), eq(31L));

        SaleReturnBody body = new SaleReturnBody();
        body.setRequestId("REQ-1");
        body.setOrderId(77L);
        body.setWarehouseId(31L);
        body.setType("partial");

        assertThrows(ServiceException.class, () -> saleReturnService.submitReturn(user, body));
    }

    @Test
    void ordinaryStoreStillMustOwnOriginalOrder() {
        StoreLoginUser user = new StoreLoginUser();
        user.setIdentity(StoreIdentities.STORE);
        user.setStoreId(10L);
        SaleOrder order = new SaleOrder();
        order.setId(77L);
        order.setStoreId(11L);
        when(saleOrderMapper.selectById(77L)).thenReturn(order);

        SaleReturnBody body = new SaleReturnBody();
        body.setRequestId("REQ-2");
        body.setOrderId(77L);
        body.setType("partial");

        assertThrows(ServiceException.class, () -> saleReturnService.submitReturn(user, body));
    }
}

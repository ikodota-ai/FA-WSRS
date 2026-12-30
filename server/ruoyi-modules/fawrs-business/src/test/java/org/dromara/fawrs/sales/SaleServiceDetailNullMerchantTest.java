package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderSalespersonMapper;
import org.dromara.fawrs.sales.service.SaleService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SaleServiceDetailNullMerchantTest {

    @Mock private SaleOrderMapper saleOrderMapper;
    @Mock private SaleOrderItemMapper saleOrderItemMapper;
    @Mock private SaleOrderSalespersonMapper saleOrderSalespersonMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private MerchantMapper merchantMapper;
    @Mock private SaleOrderQrcodeMapper orderQrcodeMapper;
    @Mock private QrcodeCodeCycleMapper codeCycleMapper;
    @Mock private WarehouseAccessService warehouseAccess;
    @InjectMocks private SaleService saleService;

    @Test
    void warehouseDetailWithNullMerchantDoesNotNpeAndShowsEnterpriseDirect() {
        SaleOrder order = new SaleOrder();
        order.setId(77L);
        order.setTenantId("952446");
        order.setStoreId(31L);
        order.setMerchantId(null);
        order.setBusinessChannel("WAREHOUSE");
        order.setReportOperatorName("仓管甲");
        when(saleOrderMapper.selectById(77L)).thenReturn(order);
        Store warehouse = new Store();
        warehouse.setId(31L);
        warehouse.setName("华东仓");
        when(storeMapper.selectById(31L)).thenReturn(warehouse);
        when(warehouseAccess.canViewOrder(any(), org.mockito.ArgumentMatchers.eq(order))).thenReturn(true);
        when(saleOrderItemMapper.selectList(any())).thenReturn(List.of());
        when(saleOrderSalespersonMapper.selectList(any())).thenReturn(List.of());
        when(orderQrcodeMapper.selectList(any())).thenReturn(List.of());
        when(codeCycleMapper.selectList(any())).thenReturn(List.of());

        StoreLoginUser employee = new StoreLoginUser();
        employee.setIdentity(StoreIdentities.EMPLOYEE);
        employee.setUserId(901L);
        Map<String, Object> detail = saleService.detail(77L, employee);

        assertEquals("企业直营", detail.get("merchantName"));
        assertEquals("华东仓", detail.get("warehouseName"));
        assertEquals("仓管甲", detail.get("operatorName"));
    }

    @Test
    void merchantCannotUseNullMerchantComparisonToCrossTenant() {
        SaleOrder order = new SaleOrder();
        order.setId(77L);
        order.setStoreId(31L);
        order.setMerchantId(20L);
        when(saleOrderMapper.selectById(77L)).thenReturn(order);
        StoreLoginUser merchant = new StoreLoginUser();
        merchant.setIdentity(StoreIdentities.MERCHANT);
        merchant.setMerchantId(21L);

        assertThrows(ServiceException.class, () -> saleService.detail(77L, merchant));
    }
}

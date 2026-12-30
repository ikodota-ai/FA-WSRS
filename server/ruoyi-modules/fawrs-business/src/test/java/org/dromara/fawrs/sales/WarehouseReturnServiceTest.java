package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.dto.WarehouseReturnScanBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.service.SaleReturnService;
import org.dromara.fawrs.sales.service.WarehouseCodeInputParser;
import org.dromara.fawrs.sales.service.WarehouseReturnService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WarehouseReturnServiceTest {

    private static final String TENANT = "952446";
    private static final Long WAREHOUSE_ID = 31L;

    @Mock private WarehouseAccessService warehouseAccess;
    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeCodeCycleMapper cycleMapper;
    @Mock private SaleOrderMapper orderMapper;
    @Mock private SaleOrderItemMapper itemMapper;
    @Mock private QrcodeSignService signService;
    @Mock private QrcodeScanLogMapper scanLogMapper;
    @Mock private SaleReturnService saleReturnService;

    private WarehouseReturnService returnService;
    private StoreLoginUser user;
    private Store warehouse;

    @BeforeEach
    void setUp() {
        returnService = new WarehouseReturnService(warehouseAccess, codeMapper, cycleMapper,
            orderMapper, itemMapper, signService, scanLogMapper, saleReturnService,
            new WarehouseCodeInputParser());
        user = new StoreLoginUser();
        user.setTenantId(TENANT);
        user.setIdentity(StoreIdentities.EMPLOYEE);
        user.setUserId(901L);
        user.setDisplayName("仓管甲");
        warehouse = new Store();
        warehouse.setId(WAREHOUSE_ID);
        warehouse.setTenantId(TENANT);
        warehouse.setOrgType(Store.ORG_WAREHOUSE);
        when(warehouseAccess.requireWarehouse(user, WAREHOUSE_ID)).thenReturn(warehouse);
    }

    @Test
    void locatesOriginalOrderFromCurrentCycleAndKeepsClaimHistoryVisible() {
        QrcodeUniqueCode code = code();
        QrcodeCodeCycle cycle = cycle(QrcodeCodeCycle.STATUS_CLAIMED);
        SaleOrder order = order("WAREHOUSE", WAREHOUSE_ID);
        SaleOrderItem item = item();
        when(codeMapper.selectOne(any())).thenReturn(code);
        when(cycleMapper.selectById(88L)).thenReturn(cycle);
        when(orderMapper.selectById(77L)).thenReturn(order);
        when(itemMapper.selectById(66L)).thenReturn(item);

        Map<String, Object> result = returnService.scan(user, scanBody("CODE-1"), "127.0.0.1", "ua");

        assertEquals(77L, result.get("orderId"));
        assertEquals("SO-77", result.get("orderNo"));
        assertEquals(66L, result.get("orderItemId"));
        assertEquals(88L, result.get("cycleId"));
        assertEquals("CLAIMED", result.get("cycleStatus"));
        assertEquals("鞋垫", result.get("productName"));
    }

    @Test
    void rejectsStoreOrderOtherWarehouseAndReturnedCycle() {
        QrcodeUniqueCode code = code();
        when(codeMapper.selectOne(any())).thenReturn(code);
        when(cycleMapper.selectById(88L)).thenReturn(cycle(QrcodeCodeCycle.STATUS_REPORTED));
        when(orderMapper.selectById(77L)).thenReturn(order("STORE", WAREHOUSE_ID));
        assertThrows(ServiceException.class,
            () -> returnService.scan(user, scanBody("CODE-1"), null, null));

        SaleOrder otherWarehouse = order("WAREHOUSE", 32L);
        when(orderMapper.selectById(77L)).thenReturn(otherWarehouse);
        assertThrows(ServiceException.class,
            () -> returnService.scan(user, scanBody("CODE-1"), null, null));

        QrcodeCodeCycle returned = cycle(QrcodeCodeCycle.STATUS_RETURNED);
        when(cycleMapper.selectById(88L)).thenReturn(returned);
        assertThrows(ServiceException.class,
            () -> returnService.scan(user, scanBody("CODE-1"), null, null));
    }

    @Test
    void acceptsMallOrderFromActualShipmentWarehouse() {
        QrcodeUniqueCode code = code();
        QrcodeCodeCycle cycle = cycle(QrcodeCodeCycle.STATUS_REPORTED);
        SaleOrder order = order("MALL", 10L);
        order.setWarehouseId(WAREHOUSE_ID);
        when(codeMapper.selectOne(any())).thenReturn(code);
        when(cycleMapper.selectById(88L)).thenReturn(cycle);
        when(orderMapper.selectById(77L)).thenReturn(order);
        when(itemMapper.selectById(66L)).thenReturn(item());

        Map<String, Object> result = returnService.scan(user, scanBody("CODE-1"), null, null);

        assertEquals(77L, result.get("orderId"));
        assertEquals("MALL", order.getBusinessChannel());
    }

    @Test
    void rejectsMallOrderFromAnotherWarehouse() {
        QrcodeUniqueCode code = code();
        SaleOrder order = order("MALL", 10L);
        order.setWarehouseId(32L);
        when(codeMapper.selectOne(any())).thenReturn(code);
        when(cycleMapper.selectById(88L)).thenReturn(cycle(QrcodeCodeCycle.STATUS_REPORTED));
        when(orderMapper.selectById(77L)).thenReturn(order);

        assertThrows(ServiceException.class,
            () -> returnService.scan(user, scanBody("CODE-1"), null, null));
    }

    @Test
    void submitForcesPartialSingleCodeRowsAndPassesWarehouseId() {
        when(saleReturnService.submitReturn(any(), any())).thenReturn(Map.of("returnId", 9L));
        SaleReturnBody body = validReturnBody();

        returnService.submit(user, body);

        ArgumentCaptor<SaleReturnBody> captor = ArgumentCaptor.forClass(SaleReturnBody.class);
        verify(saleReturnService).submitReturn(org.mockito.ArgumentMatchers.eq(user), captor.capture());
        assertEquals("partial", captor.getValue().getType());
        assertEquals(WAREHOUSE_ID, captor.getValue().getWarehouseId());
        assertEquals("CODE-1", captor.getValue().getItems().get(0).getTraceCodes().get(0));

        SaleReturnBody invalid = validReturnBody();
        invalid.getItems().get(0).setQty(2);
        assertThrows(ServiceException.class, () -> returnService.submit(user, invalid));
        verify(saleReturnService, never()).submitReturn(any(), org.mockito.ArgumentMatchers.eq(invalid));
    }

    private WarehouseReturnScanBody scanBody(String content) {
        WarehouseReturnScanBody body = new WarehouseReturnScanBody();
        body.setWarehouseId(WAREHOUSE_ID);
        body.setContent(content);
        return body;
    }

    private SaleReturnBody validReturnBody() {
        SaleReturnBody body = new SaleReturnBody();
        body.setRequestId("RET-REQ-1");
        body.setOrderId(77L);
        body.setWarehouseId(WAREHOUSE_ID);
        body.setType("void");
        body.setReason("仓库收到退货");
        SaleReturnBody.ItemInput item = new SaleReturnBody.ItemInput();
        item.setOrderItemId(66L);
        item.setQty(1);
        item.setTraceCodes(List.of("CODE-1"));
        body.setItems(List.of(item));
        return body;
    }

    private QrcodeUniqueCode code() {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(1L);
        code.setTenantId(TENANT);
        code.setUniqueValue("CODE-1");
        code.setActivityId(55L);
        code.setCurrentCycleId(88L);
        code.setStatus(QrcodeUniqueCode.STATUS_REPORTED);
        return code;
    }

    private QrcodeCodeCycle cycle(String status) {
        QrcodeCodeCycle cycle = new QrcodeCodeCycle();
        cycle.setId(88L);
        cycle.setTenantId(TENANT);
        cycle.setOrderId(77L);
        cycle.setOrderItemId(66L);
        cycle.setCodeId(1L);
        cycle.setStatus(status);
        cycle.setRewardOutcome(QrcodeCodeCycle.REWARD_SUCCESS);
        return cycle;
    }

    private SaleOrder order(String channel, Long storeId) {
        SaleOrder order = new SaleOrder();
        order.setId(77L);
        order.setTenantId(TENANT);
        order.setOrderNo("SO-77");
        order.setBusinessChannel(channel);
        order.setStoreId(storeId);
        order.setMerchantId(null);
        return order;
    }

    private SaleOrderItem item() {
        SaleOrderItem item = new SaleOrderItem();
        item.setId(66L);
        item.setOrderId(77L);
        item.setProductName("鞋垫");
        item.setColorName("均色");
        item.setSizeName("27");
        return item;
    }
}

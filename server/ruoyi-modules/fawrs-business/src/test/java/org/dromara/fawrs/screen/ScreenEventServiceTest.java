package org.dromara.fawrs.screen;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.domain.R;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.domain.SaleReturnItem;
import org.dromara.fawrs.sales.domain.SaleReturnOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnItemMapper;
import org.dromara.fawrs.sales.mapper.SaleReturnOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class ScreenEventServiceTest {

    @Mock private MallOrderMapper mallOrderMapper;
    @Mock private MallOrderItemMapper mallOrderItemMapper;
    @Mock private SaleOrderMapper saleOrderMapper;
    @Mock private SaleOrderItemMapper saleOrderItemMapper;
    @Mock private SaleReturnOrderMapper returnOrderMapper;
    @Mock private SaleReturnItemMapper returnItemMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private UserScopeService userScopeService;
    @Mock private ScreenService screenService;
    @Mock private ScreenEventService eventService;

    private ScreenEventService service;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SaleOrder.class);
        TableInfoHelper.initTableInfo(assistant, SaleOrderItem.class);
        TableInfoHelper.initTableInfo(assistant, SaleReturnOrder.class);
        TableInfoHelper.initTableInfo(assistant, SaleReturnItem.class);
        TableInfoHelper.initTableInfo(assistant, MallOrder.class);
        TableInfoHelper.initTableInfo(assistant, MallOrderItem.class);
        TableInfoHelper.initTableInfo(assistant, Store.class);
    }

    @BeforeEach
    void setUp() {
        service = new ScreenEventService(mallOrderMapper, mallOrderItemMapper,
            saleOrderMapper, saleOrderItemMapper, returnOrderMapper, returnItemMapper,
            storeMapper, userScopeService);
    }

    @Test
    void returnEventsUseOriginalOrderScopeAndNegativeValuesWithBatchLoading() {
        UserScope scope = restrictedScope();
        when(userScopeService.current()).thenReturn(scope);
        when(userScopeService.storeScopeSql(any(), anyString(), anyString()))
            .thenReturn("(merchant_id in (11) or store_id in (22))");
        when(returnOrderMapper.selectList(any())).thenReturn(List.of(
            returnOrder(901L, 101L, "TH901"), returnOrder(902L, 102L, "TH902")));
        when(saleOrderMapper.selectList(any())).thenReturn(List.of(
            saleOrder(101L, "STORE"), saleOrder(102L, "STORE")));

        SaleReturnItem firstItem = returnItem(901L);
        SaleReturnItem secondItem = returnItem(902L);
        when(returnItemMapper.selectList(any())).thenReturn(List.of(firstItem, secondItem));
        when(storeMapper.selectList(any())).thenReturn(List.of(
            store(22L, "杭州一号店"), store(33L, "杭州仓")));

        List<ScreenEventView> result = service.recent("STORE", 30, "RETURN");

        assertEquals(2, result.size());
        for (ScreenEventView event : result) {
            assertEquals("STORE_RETURN", event.eventType());
            assertEquals("RETURN", event.direction());
            assertEquals(-2, event.qty());
            assertEquals("-398.00", event.totalAmount().toPlainString());
            assertEquals("XS" + event.orderId(), event.orderNo());
            assertEquals("杭州一号店", event.orgName());
            assertEquals(33L, event.warehouseId());
            assertEquals("杭州仓", event.warehouseName());
            assertEquals("李四", event.operatorName());
            assertTrue(event.productSummary().contains("鞋垫 均色/26 ×2"));
        }
        assertEquals("TH901", result.get(0).returnNo());
        assertEquals("TH902", result.get(1).returnNo());

        ArgumentCaptor<QueryWrapper<SaleReturnOrder>> returnCaptor =
            ArgumentCaptor.forClass(QueryWrapper.class);
        verify(returnOrderMapper).selectList(returnCaptor.capture());
        String returnSql = returnCaptor.getValue().getSqlSegment();
        assertTrue(returnSql.contains("select id from sale_order"), returnSql);
        assertTrue(returnSql.contains("business_channel in ('STORE')"), returnSql);
        assertTrue(returnSql.contains("merchant_id in (11)"), returnSql);
        assertTrue(returnSql.contains("store_id in (22)"), returnSql);
        assertTrue(returnSql.contains("limit 30"), returnSql);

        verify(userScopeService).applyStoreQuery(any(QueryWrapper.class),
            eq("merchant_id"), eq("store_id"), eq(scope));
        verify(saleOrderMapper).selectList(any());
        verify(returnItemMapper).selectList(any());
        verify(storeMapper).selectList(any());
    }

    @Test
    void saleEventsKeepFieldsAndBatchLoadItemsAndOrganizations() {
        UserScope scope = restrictedScope();
        when(userScopeService.current()).thenReturn(scope);
        when(saleOrderMapper.selectList(any())).thenReturn(List.of(
            saleOrder(101L, "WAREHOUSE"), saleOrder(102L, "WAREHOUSE")));

        SaleOrderItem item = new SaleOrderItem();
        item.setOrderId(101L);
        item.setProductName("跑鞋");
        item.setColorName("黑色");
        item.setSizeName("42");
        item.setQty(3);
        when(saleOrderItemMapper.selectList(any())).thenReturn(List.of(item));
        when(storeMapper.selectList(any())).thenReturn(List.of(
            store(22L, "杭州一号店"), store(33L, "杭州仓")));

        List<ScreenEventView> result = service.recent("WAREHOUSE", 30, "SALE");

        assertEquals(2, result.size());
        ScreenEventView event = result.get(0);
        assertEquals("SALE:101", event.eventKey());
        assertEquals("WAREHOUSE_REPORT", event.eventType());
        assertEquals("WAREHOUSE", event.channel());
        assertEquals("SALE", event.direction());
        assertEquals("XS101", event.orderNo());
        assertEquals("EXT101", event.externalOrderNo());
        assertEquals(101L, event.orderId());
        assertEquals("杭州一号店", event.orgName());
        assertEquals(33L, event.warehouseId());
        assertEquals("杭州仓", event.warehouseName());
        assertEquals("王五", event.operatorName());
        assertEquals("跑鞋 黑色/42 ×3", event.productSummary());
        assertEquals(5, event.qty());
        assertEquals("598.00", event.totalAmount().toPlainString());
        assertEquals(LocalDateTime.of(2026, 12, 30, 19, 0), event.createTime());
        assertEquals("", result.get(1).productSummary());

        ArgumentCaptor<QueryWrapper<SaleOrder>> orderCaptor =
            ArgumentCaptor.forClass(QueryWrapper.class);
        verify(saleOrderMapper).selectList(orderCaptor.capture());
        String sql = orderCaptor.getValue().getSqlSegment();
        assertTrue(sql.contains("status <>"), sql);
        assertTrue(sql.contains("business_channel IN"), sql);
        assertTrue(orderCaptor.getValue().getParamNameValuePairs().containsValue("WAREHOUSE"));
        assertTrue(sql.contains("limit 30"), sql);
        verify(userScopeService).applyStoreQuery(eq(orderCaptor.getValue()),
            eq("merchant_id"), eq("store_id"), eq(scope));
        verify(saleOrderItemMapper).selectList(any());
        verify(storeMapper).selectList(any());
        verify(returnOrderMapper, never()).selectList(any());
        verify(mallOrderMapper, never()).selectList(any());
    }

    @Test
    void importEventsAreMallOnlyAndBatchLoadItemsAndStores() {
        UserScope scope = restrictedScope();
        when(userScopeService.current()).thenReturn(scope);
        when(mallOrderMapper.selectList(any())).thenReturn(List.of(
            mallOrder(501L, "MALL501", 22L), mallOrder(502L, "MALL502", 23L)));

        MallOrderItem first = new MallOrderItem();
        first.setOrderId(501L);
        first.setProductName("卫衣");
        first.setColorName("白色");
        first.setSizeName("M");
        first.setOrderedQty(2);
        MallOrderItem second = new MallOrderItem();
        second.setOrderId(501L);
        second.setProductCode("P002");
        second.setColorName("黑色");
        second.setSizeName("L");
        second.setOrderedQty(1);
        when(mallOrderItemMapper.selectList(any())).thenReturn(List.of(first, second));
        when(storeMapper.selectList(any())).thenReturn(List.of(store(22L, "杭州一号店")));

        List<ScreenEventView> result = service.recent("MALL", 20, "IMPORT");

        assertEquals(2, result.size());
        ScreenEventView event = result.get(0);
        assertEquals("IMPORT:501", event.eventKey());
        assertEquals("MALL_IMPORT", event.eventType());
        assertEquals("MALL", event.channel());
        assertEquals("IMPORT", event.direction());
        assertEquals("MALL501", event.orderNo());
        assertEquals("MALL501", event.externalOrderNo());
        assertNull(event.orderId());
        assertEquals("杭州一号店", event.orgName());
        assertNull(event.warehouseId());
        assertNull(event.warehouseName());
        assertNull(event.operatorName());
        assertEquals("卫衣 白色/M ×2；P002 黑色/L ×1", event.productSummary());
        assertEquals(3, event.qty());
        assertNull(event.totalAmount());
        assertEquals(0, result.get(1).qty());
        assertEquals("未知门店", result.get(1).orgName());

        verify(userScopeService).applyStoreQuery(any(QueryWrapper.class),
            eq("merchant_id"), eq("store_id"), eq(scope));
        verify(mallOrderItemMapper).selectList(any());
        verify(storeMapper).selectList(any());
        verify(saleOrderMapper, never()).selectList(any());
        verify(returnOrderMapper, never()).selectList(any());
    }

    @Test
    void importDirectionForNonMallChannelSkipsMallQuery() {
        when(userScopeService.current()).thenReturn(restrictedScope());

        List<ScreenEventView> result = service.recent("STORE", 20, "IMPORT");

        assertTrue(result.isEmpty());
        verify(mallOrderMapper, never()).selectList(any());
        verify(mallOrderItemMapper, never()).selectList(any());
    }

    @Test
    void recentRejectsOutOfRangeLimitBeforeQuerying() {
        assertThrows(ServiceException.class, () -> service.recent("ALL", 0, "ALL"));
        assertThrows(ServiceException.class, () -> service.recent("ALL", 101, "ALL"));
        verify(userScopeService, never()).current();
    }

    @Test
    void eventsEndpointExposesRouteAndDelegatesRawParameters() throws Exception {
        ScreenController controller = new ScreenController(screenService, eventService);
        List<ScreenEventView> expected = List.of();
        when(eventService.recent("STORE", 50, "RETURN")).thenReturn(expected);

        R<List<ScreenEventView>> response = controller.events("STORE", 50, "RETURN");

        assertSame(expected, response.getData());
        verify(eventService).recent("STORE", 50, "RETURN");
        GetMapping mapping = ScreenController.class
            .getMethod("events", String.class, int.class, String.class)
            .getAnnotation(GetMapping.class);
        assertArrayEquals(new String[]{"/events"}, mapping.value());
    }

    @Test
    void legacyMallEventsEndpointKeepsClampingAndRoute() throws Exception {
        ScreenController controller = new ScreenController(screenService, eventService);
        when(eventService.recent(eq("MALL"), org.mockito.ArgumentMatchers.anyInt(), eq("ALL")))
            .thenReturn(List.of());

        controller.mallEvents(0);
        controller.mallEvents(101);
        controller.mallEvents(20);

        verify(eventService).recent("MALL", 1, "ALL");
        verify(eventService).recent("MALL", 100, "ALL");
        verify(eventService).recent("MALL", 20, "ALL");
        GetMapping mapping = ScreenController.class
            .getMethod("mallEvents", int.class).getAnnotation(GetMapping.class);
        assertArrayEquals(new String[]{"/mall-events"}, mapping.value());
    }

    private UserScope restrictedScope() {
        return UserScope.of(Set.of(11L), Set.of(22L), Set.of(11L));
    }

    private SaleOrder saleOrder(Long id, String channel) {
        SaleOrder order = new SaleOrder();
        order.setId(id);
        order.setOrderNo("XS" + id);
        order.setExternalOrderNo("EXT" + id);
        order.setMerchantId(11L);
        order.setStoreId(22L);
        order.setWarehouseId(33L);
        order.setBusinessChannel(channel);
        order.setReportOperatorName("王五");
        order.setTotalQty(5);
        order.setTotalAmount(new BigDecimal("598.00"));
        order.setCreateTime(LocalDateTime.of(2026, 12, 30, 19, 0));
        return order;
    }

    private SaleReturnOrder returnOrder(Long id, Long orderId, String returnNo) {
        SaleReturnOrder returnOrder = new SaleReturnOrder();
        returnOrder.setId(id);
        returnOrder.setOrderId(orderId);
        returnOrder.setReturnNo(returnNo);
        returnOrder.setTotalQty(2);
        returnOrder.setTotalAmount(new BigDecimal("398.00"));
        returnOrder.setOperatorName("李四");
        returnOrder.setCreateTime(LocalDateTime.of(2026, 12, 30, 20, 0));
        return returnOrder;
    }

    private SaleReturnItem returnItem(Long returnId) {
        SaleReturnItem item = new SaleReturnItem();
        item.setReturnId(returnId);
        item.setProductName("鞋垫");
        item.setColorName("均色");
        item.setSizeName("26");
        item.setQty(2);
        return item;
    }

    private MallOrder mallOrder(Long id, String externalOrderNo, Long storeId) {
        MallOrder order = new MallOrder();
        order.setId(id);
        order.setExternalOrderNo(externalOrderNo);
        order.setMerchantId(11L);
        order.setStoreId(storeId);
        order.setCreateTime(LocalDateTime.of(2026, 12, 30, 18, 0));
        return order;
    }

    private Store store(Long id, String name) {
        Store store = new Store();
        store.setId(id);
        store.setName(name);
        return store;
    }
}

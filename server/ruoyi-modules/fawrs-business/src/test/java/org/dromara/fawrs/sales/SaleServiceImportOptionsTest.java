package org.dromara.fawrs.sales;

import org.dromara.fawrs.billing.service.BillingNotifyService;
import org.dromara.fawrs.billing.service.BillingParamService;
import org.dromara.fawrs.billing.service.BillingService;
import org.dromara.fawrs.erp.service.ErpGateway;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.notify.event.SaleReportedEvent;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.mapper.QrcodeCodeCycleMapper;
import org.dromara.fawrs.qrcode.service.QrcodeReportService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderSalespersonMapper;
import org.dromara.fawrs.sales.service.ErpPushService;
import org.dromara.fawrs.sales.service.SaleReportContext;
import org.dromara.fawrs.sales.service.SaleReportContextResolver;
import org.dromara.fawrs.sales.service.SaleService;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SaleServiceImportOptionsTest {

    @Mock private SaleOrderMapper saleOrderMapper;
    @Mock private SaleOrderItemMapper saleOrderItemMapper;
    @Mock private SaleOrderSalespersonMapper saleOrderSalespersonMapper;
    @Mock private UserScopeService userScopeService;
    @Mock private SalespersonMapper salespersonMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private MerchantMapper merchantMapper;
    @Mock private WarehouseAccessService warehouseAccess;
    @Mock private ProductService productService;
    @Mock private ErpGateway erpGateway;
    @Mock private BillingService billingService;
    @Mock private BillingParamService billingParamService;
    @Mock private BillingNotifyService billingNotifyService;
    @Mock private ErpPushService erpPushService;
    @Mock private QrcodeReportService qrcodeReportService;
    @Mock private SaleReportContextResolver reportContextResolver;
    @Mock private SaleOrderQrcodeMapper orderQrcodeMapper;
    @Mock private QrcodeCodeCycleMapper codeCycleMapper;
    @Mock private ApplicationEventPublisher eventPublisher;

    private SaleService saleService;
    private Store store;

    @BeforeEach
    void setUp() {
        saleService = new SaleService(saleOrderMapper, saleOrderItemMapper, saleOrderSalespersonMapper,
            userScopeService, salespersonMapper, storeMapper, merchantMapper, warehouseAccess,
            productService, erpGateway, billingService,
            billingParamService, billingNotifyService, erpPushService, qrcodeReportService,
            reportContextResolver, orderQrcodeMapper, codeCycleMapper, eventPublisher);
        store = new Store();
        store.setId(10L);
        store.setTenantId("100001");
        store.setMerchantId(20L);
        store.setStatus("0");
    }

    @Test
    void mallImportWithoutStaffKeepsEmptySalespersonsAndPersistsExternalFields() {
        LocalDateTime saleTime = LocalDateTime.of(2026, 12, 28, 21, 30);
        when(reportContextResolver.resolve(any(), eq(10L), isNull()))
            .thenReturn(new SaleReportContext(store, null, null));
        Product product = new Product();
        product.setCode("P001");
        product.setName("测试商品");
        product.setRetailPrice(new BigDecimal("199.00"));
        ProductSku sku = new ProductSku();
        sku.setId(900L);
        sku.setColorName("黑色");
        sku.setSizeName("40");
        when(productService.findBySkuId(900L)).thenReturn(Map.of(
            "product", product, "sku", sku, "barcode", "BC001"));
        when(saleOrderMapper.insert(any(SaleOrder.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SaleOrder.class).setId(77L);
            return 1;
        });

        StoreLoginUser admin = new StoreLoginUser();
        admin.setTenantId("100001");
        admin.setIdentity("admin");
        admin.setUserId(1L);
        admin.setDisplayName("后台补报");

        SaleSubmitBody body = new SaleSubmitBody();
        body.setRequestId("a".repeat(64));
        body.setSource("mall");
        body.setStoreId(10L);
        SaleSubmitBody.ItemInput item = new SaleSubmitBody.ItemInput();
        item.setSkuId(900L);
        item.setQty(1);
        item.setTraceCodes(List.of("TRACE001"));
        body.setItems(List.of(item));

        SaleSubmitOptions options = SaleSubmitOptions.manualMall(
            55L, "MCH001", "EXT001", "b".repeat(64), saleTime);
        saleService.submit(admin, body, options);

        ArgumentCaptor<SaleOrder> captor = ArgumentCaptor.forClass(SaleOrder.class);
        verify(saleOrderMapper).insert(captor.capture());
        SaleOrder order = captor.getValue();
        assertEquals("mall", order.getSource());
        assertEquals("MANUAL", order.getReportChannel());
        assertEquals("EXT001", order.getExternalOrderNo());
        assertEquals("MCH001", order.getExternalMchId());
        assertEquals("b".repeat(64), order.getExternalPayloadHash());
        assertEquals(55L, order.getImportBatchId());
        assertEquals(saleTime, order.getExternalSaleTime());
        assertEquals(saleTime.toLocalDate(), order.getBizDate());
        assertEquals("MALL", order.getBusinessChannel());
        assertEquals("admin", order.getReportOperatorType());
        assertEquals(1L, order.getReportOperatorId());
        assertEquals("后台补报", order.getReportOperatorName());
        verify(saleOrderSalespersonMapper, never()).insert(any(org.dromara.fawrs.sales.domain.SaleOrderSalesperson.class));
    }

    @Test
    void mallShipmentKeepsWarehouseAndUsesOrderAttributionStore() {
        Store warehouse = new Store();
        warehouse.setId(90L);
        warehouse.setTenantId("100001");
        warehouse.setOrgType("WAREHOUSE");
        when(reportContextResolver.resolve(any(), eq(90L), isNull()))
            .thenReturn(new SaleReportContext(warehouse, null, null));
        when(storeMapper.selectById(10L)).thenReturn(store);
        Salesperson owner = new Salesperson();
        owner.setId(55L);
        owner.setTenantId("100001");
        owner.setStoreId(10L);
        owner.setStatus("0");
        when(salespersonMapper.selectById(55L)).thenReturn(owner);
        when(salespersonMapper.selectList(any())).thenReturn(List.of(owner));
        Product product = new Product();
        product.setCode("P001");
        product.setName("测试商品");
        product.setRetailPrice(new BigDecimal("199.00"));
        ProductSku sku = new ProductSku();
        sku.setId(900L);
        sku.setColorName("黑色");
        sku.setSizeName("40");
        when(productService.findBySkuId(900L)).thenReturn(Map.of(
            "product", product, "sku", sku, "barcode", "BC001"));
        when(saleOrderMapper.insert(any(SaleOrder.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, SaleOrder.class).setId(78L);
            return 1;
        });

        StoreLoginUser employee = new StoreLoginUser();
        employee.setTenantId("100001");
        employee.setIdentity("employee");
        employee.setUserId(2L);
        employee.setDisplayName("仓管甲");

        SaleSubmitBody body = new SaleSubmitBody();
        body.setRequestId("mall-ship-request-1");
        body.setSource("scan");
        body.setStoreId(90L);
        SaleSubmitBody.ItemInput item = new SaleSubmitBody.ItemInput();
        item.setSkuId(900L);
        item.setQty(1);
        item.setTraceCodes(List.of("TRACE002"));
        body.setItems(List.of(item));

        SaleSubmitOptions options = SaleSubmitOptions.mallShipment(
            123L, 90L, 10L, 55L);
        saleService.submit(employee, body, options);

        ArgumentCaptor<SaleOrder> captor = ArgumentCaptor.forClass(SaleOrder.class);
        verify(saleOrderMapper).insert(captor.capture());
        SaleOrder order = captor.getValue();
        assertEquals("MALL", order.getBusinessChannel());
        assertEquals(10L, order.getStoreId());
        assertEquals(20L, order.getMerchantId());
        assertEquals(90L, order.getWarehouseId());
        assertEquals(123L, order.getMallOrderId());
        assertEquals(78L, order.getId());
        verify(eventPublisher).publishEvent(any(SaleReportedEvent.class));
    }
}

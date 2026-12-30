package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.dto.WarehouseShipBody;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.service.SaleService;
import org.dromara.fawrs.sales.service.WarehouseCodeInputParser;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.dromara.fawrs.sales.service.WarehouseShipService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WarehouseShipServiceTest {

    private static final String TENANT = "952446";
    private static final Long WAREHOUSE_ID = 31L;

    @Mock private WarehouseAccessService warehouseAccess;
    @Mock private QrcodeUniqueCodeMapper codeMapper;
    @Mock private QrcodeScanLogMapper scanLogMapper;
    @Mock private QrcodeSignService signService;
    @Mock private SaleService saleService;
    @Mock private ProductService productService;

    private WarehouseShipService shipService;
    private Store warehouse;
    private StoreLoginUser user;

    @BeforeEach
    void setUp() {
        shipService = new WarehouseShipService(warehouseAccess, codeMapper, scanLogMapper,
            signService, saleService, productService, new WarehouseCodeInputParser());
        warehouse = new Store();
        warehouse.setId(WAREHOUSE_ID);
        warehouse.setTenantId(TENANT);
        warehouse.setOrgType(Store.ORG_WAREHOUSE);
        warehouse.setStatus("0");
        user = new StoreLoginUser();
        user.setTenantId(TENANT);
        user.setIdentity(StoreIdentities.EMPLOYEE);
        user.setUserId(901L);
        user.setDisplayName("仓管甲");
        when(warehouseAccess.requireWarehouse(user, WAREHOUSE_ID)).thenReturn(warehouse);
    }

    @Test
    void groupsCodesBySkuAndSubmitsWithoutClaimOwnerOrSalespersons() {
        when(codeMapper.selectOne(any())).thenReturn(code(1L, "CODE-1", 900L, "BC-900"),
            code(2L, "CODE-2", 900L, "BC-900"), code(3L, "CODE-3", 901L, "BC-901"));
        when(saleService.submit(any(), any(), any())).thenReturn(Map.of("orderId", 77L));

        WarehouseShipBody body = body(List.of("CODE-1", "CODE-2", "CODE-3"));
        shipService.ship(user, body);

        ArgumentCaptor<SaleSubmitBody> bodyCaptor = ArgumentCaptor.forClass(SaleSubmitBody.class);
        ArgumentCaptor<SaleSubmitOptions> optionsCaptor = ArgumentCaptor.forClass(SaleSubmitOptions.class);
        verify(saleService).submit(org.mockito.ArgumentMatchers.eq(user), bodyCaptor.capture(),
            optionsCaptor.capture());
        SaleSubmitBody submitted = bodyCaptor.getValue();
        assertEquals("REQ-1", submitted.getRequestId());
        assertEquals(WAREHOUSE_ID, submitted.getStoreId());
        assertNull(submitted.getClaimSalespersonId());
        assertNull(submitted.getSalespersonIds());
        assertEquals(2, submitted.getItems().size());
        SaleSubmitBody.ItemInput first = submitted.getItems().get(0);
        assertEquals(2, first.getQty());
        assertEquals(List.of("CODE-1", "CODE-2"), first.getTraceCodes());
        assertEquals(900L, first.getSkuId());
        assertEquals("WAREHOUSE", optionsCaptor.getValue().businessChannel());
        assertEquals(Boolean.TRUE, optionsCaptor.getValue().allowEmptySalespersons());
    }

    @Test
    void rejectsDuplicateAndAlreadyReportedCodesWithoutSubmitting() {
        when(codeMapper.selectOne(any())).thenReturn(code(1L, "CODE-1", 900L, "BC-900"));
        assertThrows(ServiceException.class, () -> shipService.ship(user,
            body(List.of("CODE-1", "CODE-1"))));
        verify(saleService, never()).submit(any(), any(), any());

        QrcodeUniqueCode reported = code(2L, "CODE-2", 900L, "BC-900");
        reported.setStatus(QrcodeUniqueCode.STATUS_REPORTED);
        when(codeMapper.selectOne(any())).thenReturn(reported);
        assertThrows(ServiceException.class, () -> shipService.ship(user, body(List.of("CODE-2"))));
        verify(saleService, never()).submit(any(), any(), any());
    }

    @Test
    void rejectsMoreThanOneThousandCodesAndMissingCode() {
        List<String> contents = new ArrayList<>();
        for (int index = 0; index < 1001; index++) {
            contents.add("CODE-" + index);
        }
        assertThrows(ServiceException.class, () -> shipService.ship(user, body(contents)));
        verify(codeMapper, never()).selectOne(any());

        when(codeMapper.selectOne(any())).thenReturn(null);
        assertThrows(ServiceException.class, () -> shipService.ship(user, body(List.of("UNKNOWN"))));
        verify(saleService, never()).submit(any(), any(), any());
    }

    private WarehouseShipBody body(List<String> contents) {
        WarehouseShipBody body = new WarehouseShipBody();
        body.setRequestId("REQ-1");
        body.setWarehouseId(WAREHOUSE_ID);
        body.setContents(contents);
        return body;
    }

    private QrcodeUniqueCode code(Long id, String value, Long skuId, String barcode) {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setId(id);
        code.setTenantId(TENANT);
        code.setUniqueValue(value);
        code.setSkuId(skuId);
        code.setBarcode(barcode);
        code.setActivityId(55L);
        code.setStatus(QrcodeUniqueCode.STATUS_UNREPORTED);
        return code;
    }
}

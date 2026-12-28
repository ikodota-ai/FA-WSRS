package org.dromara.fawrs.sales;

import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.sales.dto.MallSaleImportRow;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.service.MallSaleImportValidator.OrderGroup;
import org.dromara.fawrs.sales.service.MallSaleOrderWriter;
import org.dromara.fawrs.sales.service.SaleService;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MallSaleOrderWriterTest {

    @Mock private SaleService saleService;

    @Test
    void buildsOneItemPerCodeAndKeepsNoOwnerWhenStaffAbsent() {
        when(saleService.submit(any(), any(), any())).thenReturn(Map.of());
        Store store = new Store();
        store.setId(10L);
        Salesperson staff = new Salesperson();
        staff.setId(11L);
        MallSaleImportRow first = row("CODE1");
        MallSaleImportRow second = row("https://example.com/c?c=CODE2&s=123");
        OrderGroup group = new OrderGroup("EXT1", "hash", List.of(first, second), store, null,
            LocalDateTime.of(2026, 12, 28, 20, 0), false);

        new MallSaleOrderWriter(saleService).write("100001", 99L, "MCH1", List.of(group), 1L, "admin");

        ArgumentCaptor<SaleSubmitBody> bodyCaptor = ArgumentCaptor.forClass(SaleSubmitBody.class);
        ArgumentCaptor<SaleSubmitOptions> optionsCaptor = ArgumentCaptor.forClass(SaleSubmitOptions.class);
        verify(saleService).submit(any(), bodyCaptor.capture(), optionsCaptor.capture());
        SaleSubmitBody body = bodyCaptor.getValue();
        assertEquals(10L, body.getStoreId());
        assertNull(body.getClaimSalespersonId());
        assertEquals(2, body.getItems().size());
        assertEquals(List.of("CODE1"), body.getItems().get(0).getTraceCodes());
        assertEquals(List.of("CODE2"), body.getItems().get(1).getTraceCodes());
        assertEquals("mall", body.getSource());
        SaleSubmitOptions options = optionsCaptor.getValue();
        assertEquals(99L, options.importBatchId());
        assertEquals("EXT1", options.externalOrderNo());
        assertEquals("MCH1", options.externalMchId());
        assertEquals("hash", options.externalPayloadHash());
        assertEquals(LocalDateTime.of(2026, 12, 28, 20, 0), options.externalSaleTime());
    }

    private MallSaleImportRow row(String code) {
        MallSaleImportRow row = new MallSaleImportRow();
        row.setExternalOrderNo("EXT1");
        row.setTraceCode(code);
        row.setSkuId(20L);
        row.setBarcode("BAR1");
        return row;
    }
}

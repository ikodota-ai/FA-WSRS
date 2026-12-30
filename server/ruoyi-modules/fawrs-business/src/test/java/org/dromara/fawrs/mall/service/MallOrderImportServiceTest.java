package org.dromara.fawrs.mall.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.fawrs.mall.domain.MallOrder;
import org.dromara.fawrs.mall.domain.MallOrderItem;
import org.dromara.fawrs.mall.domain.MallImportRow;
import org.dromara.fawrs.mall.dto.MallOrderExcelRow;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.mall.mapper.MallImportRowMapper;
import org.dromara.fawrs.mall.mapper.MallOrderItemMapper;
import org.dromara.fawrs.mall.mapper.MallOrderMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleImportBatch;
import org.dromara.fawrs.sales.mapper.SaleImportBatchMapper;
import org.dromara.system.mapper.SysTenantMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class MallOrderImportServiceTest {

    @Mock private SaleImportBatchMapper batchMapper;
    @Mock private MallOrderMapper orderMapper;
    @Mock private MallOrderItemMapper itemMapper;
    @Mock private MallImportRowMapper importRowMapper;
    @Mock private SysTenantMapper tenantMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private SalespersonMapper salespersonMapper;
    @Mock private MallSkuMatcher skuMatcher;
    @Mock private ObjectMapper objectMapper;

    @InjectMocks private MallOrderImportService service;

    @Test
    void duplicateOrderDoesNotInsertItems() {
        when(orderMapper.selectOne(any())).thenReturn(existingOrder());
        SaleImportBatch batch = batch();

        MallOrderImportService.ImportOutcome outcome = service.importRowsForTest(
            "952446", "MCH1", batch, List.of(prepared("M1", 2, found())), 1L);

        assertThat(outcome.duplicateCount()).isEqualTo(1);
        assertThat(outcome.newOrderCount()).isZero();
        verify(itemMapper, never()).insert(any(MallOrderItem.class));
    }

    @Test
    void allSkippedRowsDoNotCreateEmptyOrder() {
        SaleImportBatch batch = batch();
        MallSkuMatcher.Match missed = MallSkuMatcher.Match.missed("FA 无此商品/SKU");

        MallOrderImportService.ImportOutcome outcome = service.importRowsForTest(
            "952446", "MCH1", batch, List.of(prepared("M2", 3, missed)), 1L);

        assertThat(outcome.newOrderCount()).isZero();
        assertThat(batch.getSkippedRows()).isEqualTo(1);
        assertThat(batch.getSkippedQuantity()).isEqualTo(3);
        verify(orderMapper, never()).insert(any(MallOrder.class));
        verify(itemMapper, never()).insert(any(MallOrderItem.class));
    }

    @Test
    void matchedRowsCreateOrderAndSnapshotItems() {
        when(orderMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            invocation.getArgument(0, MallOrder.class).setId(100L);
            return 1;
        }).when(orderMapper).insert(any(MallOrder.class));
        SaleImportBatch batch = batch();

        MallOrderImportService.ImportOutcome outcome = service.importRowsForTest(
            "952446", "MCH1", batch, List.of(prepared("M3", 2, found())), 1L);

        assertThat(outcome.newOrderCount()).isEqualTo(1);
        ArgumentCaptor<MallOrderItem> captor = ArgumentCaptor.forClass(MallOrderItem.class);
        verify(itemMapper).insert(captor.capture());
        MallOrderItem item = captor.getValue();
        assertThat(item.getOrderId()).isEqualTo(100L);
        assertThat(item.getSkuId()).isEqualTo(11L);
        assertThat(item.getOrderedQty()).isEqualTo(2);
        assertThat(item.getShippedQty()).isZero();
        assertThat(item.getProductCode()).isEqualTo("A1");
        assertThat(batch.getOrderCount()).isEqualTo(1);
    }

    @Test
    void reprocessedSkippedRowAddsQuantityToExistingOrder() {
        SaleImportBatch batch = batch();
        MallOrder order = existingOrder();
        order.setStatus(MallOrder.STATUS_PARTIAL);
        MallOrderItem item = new MallOrderItem();
        item.setId(200L);
        item.setOrderId(50L);
        item.setSkuId(11L);
        item.setOrderedQty(3);
        item.setShippedQty(1);
        MallImportRow skipped = new MallImportRow();
        skipped.setId(300L);
        skipped.setBatchId(900L);
        skipped.setExternalOrderNo("M1");
        skipped.setRawBarcode("BT001");
        skipped.setRawProductCode("A1");
        skipped.setRawColorName("均色");
        skipped.setRawSizeName("26");
        skipped.setRawQty(2);
        skipped.setResultStatus(MallImportRow.RESULT_SKIPPED_NO_SKU);

        when(importRowMapper.selectList(any())).thenReturn(List.of(skipped));
        when(skuMatcher.match(any(), any(), any(), any(), any())).thenReturn(found());
        when(orderMapper.selectOne(any())).thenReturn(order);
        when(itemMapper.selectOne(any())).thenReturn(item);

        int processed = service.reprocessSkippedForTest(
            "952446", "MCH1", batch, 1L);

        assertThat(processed).isEqualTo(1);
        assertThat(item.getOrderedQty()).isEqualTo(5);
        verify(itemMapper).updateById(item);
        verify(importRowMapper).updateById(skipped);
        assertThat(skipped.getReprocessedTime()).isNotNull();
    }

    @Test
    void preparedRowsKeepResolvedStoreAttribution() {
        MallOrderExcelRow source = new MallOrderExcelRow();
        source.setRowNo(2);
        source.setExternalOrderNo("M4");
        source.setBarcode("BT001");
        source.setQty(1);
        source.setStoreCode("S00001");
        Store store = new Store();
        store.setId(10L);
        store.setTenantId("952446");
        store.setMerchantId(20L);
        store.setCode("S00001");
        store.setStatus("0");

        when(skuMatcher.match(any(), any(), any(), any(), any())).thenReturn(found());
        when(storeMapper.selectOne(any())).thenReturn(store);

        List<MallOrderImportService.PreparedRow> rows = service.prepareRows(
            "952446", List.of(source));

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).error()).isNull();
        assertThat(rows.get(0).store()).isNotNull();
        assertThat(rows.get(0).store().getId()).isEqualTo(10L);
    }

    private SaleImportBatch batch() {
        SaleImportBatch batch = new SaleImportBatch();
        batch.setId(900L);
        batch.setTenantId("952446");
        batch.setOrderCount(0);
        batch.setDuplicateCount(0);
        batch.setErrorCount(0);
        batch.setSkippedRows(0);
        batch.setSkippedQuantity(0);
        return batch;
    }

    private MallOrder existingOrder() {
        MallOrder order = new MallOrder();
        order.setId(50L);
        order.setTenantId("952446");
        order.setExternalOrderNo("M1");
        return order;
    }

    private MallOrderImportService.PreparedRow prepared(String orderNo, int qty,
                                                         MallSkuMatcher.Match match) {
        return new MallOrderImportService.PreparedRow(2, orderNo, qty, null, null, null,
            match, null, "{}");
    }

    private MallSkuMatcher.Match found() {
        return new MallSkuMatcher.Match(true, 11L, 1L, "BT001", "A1", "商品A",
            "均色", "26", new BigDecimal("199.00"), null);
    }
}

package org.dromara.fawrs.sales;

import org.dromara.fawrs.sales.dto.MallSaleImportRow;
import org.dromara.fawrs.sales.service.MallSalePayloadHasher;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@Tag("dev")
class MallSalePayloadHasherTest {

    @Test
    void ignoresExcelRowOrderAndRowNumber() {
        MallSaleImportRow first = row("EXT1", "CODE1");
        first.setRowNumber(2);
        MallSaleImportRow second = row("EXT1", "CODE2");
        second.setRowNumber(3);

        String forward = MallSalePayloadHasher.hash(List.of(first, second));
        String reverse = MallSalePayloadHasher.hash(List.of(second, first));

        assertEquals(64, forward.length());
        assertEquals(forward, reverse);
    }

    @Test
    void changesWhenBusinessContentChanges() {
        MallSaleImportRow first = row("EXT1", "CODE1");
        MallSaleImportRow second = row("EXT1", "CODE2");
        String original = MallSalePayloadHasher.hash(List.of(first, second));
        second.setRemark("不同备注");

        assertNotEquals(original, MallSalePayloadHasher.hash(List.of(first, second)));
    }

    private MallSaleImportRow row(String orderNo, String code) {
        MallSaleImportRow row = new MallSaleImportRow();
        row.setExternalOrderNo(orderNo);
        row.setTraceCode(code);
        row.setStoreCode("S00001");
        row.setSaleTime("2026-12-28 20:00:00");
        return row;
    }
}

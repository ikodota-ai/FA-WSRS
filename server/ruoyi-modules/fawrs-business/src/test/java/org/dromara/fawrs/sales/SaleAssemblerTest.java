package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.dromara.fawrs.sales.service.SaleAssembler;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 报销售装配（同码合并/数量校验）单元测试
 */
@Tag("dev")
class SaleAssemblerTest {

    private SaleSubmitBody.ItemInput item(String barcode, Integer qty) {
        SaleSubmitBody.ItemInput item = new SaleSubmitBody.ItemInput();
        item.setBarcode(barcode);
        item.setQty(qty);
        return item;
    }

    @Test
    @DisplayName("同条码合并：数量累加、保持首次出现顺序")
    void mergeSameBarcode() {
        List<SaleSubmitBody.ItemInput> merged = SaleAssembler.mergeItems(List.of(
            item("A001", 2), item("B002", 1), item("A001", 3)));
        assertEquals(2, merged.size());
        assertEquals("A001", merged.get(0).getBarcode());
        assertEquals(5, merged.get(0).getQty());
        assertEquals("B002", merged.get(1).getBarcode());
        assertEquals(1, merged.get(1).getQty());
    }

    @Test
    @DisplayName("数量为 null 默认 1")
    void nullQtyDefaultsToOne() {
        List<SaleSubmitBody.ItemInput> merged = SaleAssembler.mergeItems(List.of(item("A001", null)));
        assertEquals(1, merged.get(0).getQty());
    }

    @Test
    @DisplayName("条码去空格后合并")
    void trimsBarcode() {
        List<SaleSubmitBody.ItemInput> merged = SaleAssembler.mergeItems(List.of(
            item(" A001 ", 1), item("A001", 2)));
        assertEquals(1, merged.size());
        assertEquals(3, merged.get(0).getQty());
    }

    @Test
    @DisplayName("数量必须大于 0")
    void rejectsNonPositiveQty() {
        assertThrows(ServiceException.class, () -> SaleAssembler.mergeItems(List.of(item("A001", 0))));
        assertThrows(ServiceException.class, () -> SaleAssembler.mergeItems(List.of(item("A001", -1))));
    }

    @Test
    @DisplayName("空条码/空明细拒绝")
    void rejectsBlankBarcodeAndEmptyList() {
        assertThrows(ServiceException.class, () -> SaleAssembler.mergeItems(List.of(item("  ", 1))));
        assertThrows(ServiceException.class, () -> SaleAssembler.mergeItems(new ArrayList<>()));
        assertThrows(ServiceException.class, () -> SaleAssembler.mergeItems(null));
    }
}

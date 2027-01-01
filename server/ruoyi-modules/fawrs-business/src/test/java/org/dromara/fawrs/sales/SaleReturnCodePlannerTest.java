package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.service.SaleReturnCodePlanner;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class SaleReturnCodePlannerTest {

    private static final Set<Long> MANAGED = Set.of(11L, 12L);

    private SaleReturnBody.ItemInput req(long itemId, int qty, String... codes) {
        SaleReturnBody.ItemInput input = new SaleReturnBody.ItemInput();
        input.setOrderItemId(itemId);
        input.setQty(qty);
        if (codes.length > 0) {
            input.setTraceCodes(List.of(codes));
        }
        return input;
    }

    private List<SaleReturnCodePlanner.CodeRef> codes() {
        return List.of(
            new SaleReturnCodePlanner.CodeRef(11L, 101L, 201L, "C1"),
            new SaleReturnCodePlanner.CodeRef(11L, 102L, 202L, "C2"),
            new SaleReturnCodePlanner.CodeRef(12L, 103L, 203L, "C3")
        );
    }

    @Test
    void partialSelectsExactCodesForRequestedQuantity() {
        List<SaleReturnCodePlanner.Selection> result = SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 2, "C1", "C2")), codes(), MANAGED, false);

        assertEquals(2, result.size());
        assertEquals(201L, result.get(0).cycleId());
        assertEquals("C2", result.get(1).uniqueValue());
    }

    @Test
    void partialRejectsMissingAndExtraCodes() {
        assertThrows(ServiceException.class, () -> SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 2, "C1")), codes(), MANAGED, false));
        assertThrows(ServiceException.class, () -> SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 1, "C1", "C2")), codes(), MANAGED, false));
    }

    @Test
    void partialRejectsCodeFromAnotherItemAndDuplicateValues() {
        assertThrows(ServiceException.class, () -> SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 1, "C3")), codes(), MANAGED, false));
        assertThrows(ServiceException.class, () -> SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 2, "C1", "C1")), codes(), MANAGED, false));
    }

    @Test
    void newManagedItemRequiresTraceCodes() {
        assertThrows(ServiceException.class, () -> SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 1)), codes(), MANAGED, false));
    }

    @Test
    void unmanagedItemWithoutCodesUsesQuantityOnly() {
        List<SaleReturnCodePlanner.Selection> result = SaleReturnCodePlanner.plan(
            "partial", List.of(req(99, 2)), List.of(), Set.of(), false);

        assertTrue(result.isEmpty());
    }

    @Test
    void legacyOrderWithoutScannedCodesUsesQuantityFallback() {
        assertTrue(SaleReturnCodePlanner.plan(
            "partial", List.of(req(11, 1)), codes(), MANAGED, true).isEmpty());
    }

    @Test
    void voidSelectsAllCurrentCodesRegardlessOfRequestBody() {
        List<SaleReturnCodePlanner.Selection> result = SaleReturnCodePlanner.plan(
            "void", null, codes(), MANAGED, false);

        assertEquals(3, result.size());
    }
}

package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderItem;
import org.dromara.fawrs.sales.dto.SaleReturnBody;
import org.dromara.fawrs.sales.service.SaleReturnAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 退货装配单测：可退数量校验、超退拦截、部分退金额、整单作废状态机
 */
@Tag("dev")
class SaleReturnAssemblerTest {

    private SaleOrder order(String status) {
        SaleOrder order = new SaleOrder();
        order.setId(1L);
        order.setStatus(status);
        return order;
    }

    private SaleOrderItem item(long id, int qty, int returnedQty, String unitPrice) {
        SaleOrderItem item = new SaleOrderItem();
        item.setId(id);
        item.setProductName("测试鞋");
        item.setColorName("黑色");
        item.setSizeName("40码");
        item.setQty(qty);
        item.setReturnedQty(returnedQty);
        item.setUnitPrice(new BigDecimal(unitPrice));
        return item;
    }

    private SaleReturnBody.ItemInput req(long orderItemId, int qty) {
        SaleReturnBody.ItemInput input = new SaleReturnBody.ItemInput();
        input.setOrderItemId(orderItemId);
        input.setQty(qty);
        return input;
    }

    @Test
    @DisplayName("部分退：可退数量内成功，金额=吊牌价×退数，原单转部分退货")
    void partialReturnOk() {
        List<SaleOrderItem> items = List.of(item(11, 3, 1, "199.00"), item(12, 2, 0, "299.00"));
        SaleReturnAssembler.ReturnPlan plan = SaleReturnAssembler.buildPlan(
            order("submitted"), items, "partial", List.of(req(11, 2), req(12, 1)));
        assertEquals("partial", plan.type());
        assertEquals(2, plan.lines().size());
        assertEquals(3, plan.totalQty());
        assertEquals(new BigDecimal("697.00"), plan.totalAmount());
        assertEquals("partial_returned", plan.newOrderStatus());
    }

    @Test
    @DisplayName("部分退：超过可退数量（含同行多次累加）被拦截")
    void partialReturnExceedsRemaining() {
        List<SaleOrderItem> items = List.of(item(11, 3, 1, "199.00"));
        ServiceException e1 = assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("submitted"), items, "partial", List.of(req(11, 3))));
        assertTrue(e1.getMessage().contains("可退数量不足"));
        // 同一明细两行各不超、累加超 → 同样拦截
        assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("submitted"), items, "partial", List.of(req(11, 1), req(11, 2))));
        // 已退过的单继续退到刚好可退 → 允许
        SaleReturnAssembler.ReturnPlan plan = SaleReturnAssembler.buildPlan(
            order("partial_returned"), items, "partial", List.of(req(11, 2)));
        assertEquals(2, plan.totalQty());
    }

    @Test
    @DisplayName("整单作废：退全部剩余，原单转已作废；已全退的单不可再作废")
    void voidReturn() {
        List<SaleOrderItem> items = List.of(item(11, 3, 1, "199.00"), item(12, 2, 0, "299.00"));
        SaleReturnAssembler.ReturnPlan plan = SaleReturnAssembler.buildPlan(
            order("partial_returned"), items, "void", null);
        assertEquals("voided", plan.newOrderStatus());
        assertEquals(4, plan.totalQty(), "作废退剩余：2+2");
        assertEquals(new BigDecimal("996.00"), plan.totalAmount());

        List<SaleOrderItem> allReturned = List.of(item(11, 3, 3, "199.00"));
        assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("partial_returned"), allReturned, "void", null));
    }

    @Test
    @DisplayName("状态机：已作废终态不可再退；退货类型非法报错")
    void statusMachine() {
        List<SaleOrderItem> items = List.of(item(11, 3, 0, "199.00"));
        ServiceException e = assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("voided"), items, "partial", List.of(req(11, 1))));
        assertTrue(e.getMessage().contains("不可退货"));
        assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("submitted"), items, "unknown", List.of(req(11, 1))));
        // 明细不属于该单
        assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("submitted"), items, "partial", List.of(req(99, 1))));
        // 数量为 0
        assertThrows(ServiceException.class, () ->
            SaleReturnAssembler.buildPlan(order("submitted"), items, "partial", List.of(req(11, 0))));
    }
}

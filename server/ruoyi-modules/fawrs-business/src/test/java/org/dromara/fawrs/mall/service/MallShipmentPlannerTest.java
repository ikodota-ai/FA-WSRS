package org.dromara.fawrs.mall.service;

import org.dromara.common.core.exception.ServiceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("dev")
class MallShipmentPlannerTest {

    private final MallShipmentPlanner planner = new MallShipmentPlanner();

    @Test
    void rejectsUnknownSkuWithoutOverride() {
        List<MallShipmentPlanner.OrderItem> orderItems = List.of(
            new MallShipmentPlanner.OrderItem(1L, 11L, 5, 0));

        assertThatThrownBy(() -> planner.plan(orderItems,
            List.of(new MallShipmentPlanner.ScanSku(22L, 1)), false, null))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("订单中不存在的 SKU");
    }

    @Test
    void rejectsOverShipmentAndAllowsAuditedOverride() {
        List<MallShipmentPlanner.OrderItem> orderItems = List.of(
            new MallShipmentPlanner.OrderItem(1L, 11L, 1, 0));
        List<MallShipmentPlanner.ScanSku> scans = List.of(
            new MallShipmentPlanner.ScanSku(11L, 2));

        assertThatThrownBy(() -> planner.plan(orderItems, scans, false, null))
            .hasMessageContaining("超过订购数量");

        MallShipmentPlanner.Plan plan = planner.plan(orderItems, scans, true, "客户要求补发");
        assertThat(plan.exceptions()).hasSize(1);
        assertThat(plan.exceptions().get(0).exceptionType()).isEqualTo("OVER_QTY");
        assertThat(plan.addShippedQtyByItem().get(1L)).isEqualTo(1);
    }

    @Test
    void overrideRequiresReason() {
        List<MallShipmentPlanner.OrderItem> orderItems = List.of(
            new MallShipmentPlanner.OrderItem(1L, 11L, 1, 0));

        assertThatThrownBy(() -> planner.plan(orderItems,
            List.of(new MallShipmentPlanner.ScanSku(11L, 2)), true, " "))
            .hasMessageContaining("异常发货必须填写原因");
    }
}

package org.dromara.fawrs.mall.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dev")
class MallOrderImportPlannerTest {

    private final MallOrderImportPlanner planner = new MallOrderImportPlanner();

    @Test
    void keepsMatchedRowsAndSkipsMissingSku() {
        MallOrderImportPlanner.Result result = planner.plan(List.of(
            new MallOrderImportPlanner.InputRow(2, "M1", 11L, "BT001", 2, null),
            new MallOrderImportPlanner.InputRow(3, "M1", null, "OTHER", 1, "FA 无此商品/SKU")
        ));

        MallOrderImportPlanner.OrderPlan order = result.orders().get("M1");
        assertThat(order.accepted()).hasSize(1);
        assertThat(order.accepted().get(0).qty()).isEqualTo(2);
        assertThat(result.skipped()).hasSize(1);
        assertThat(result.skipped().get(0).rowNo()).isEqualTo(3);
    }

    @Test
    void doesNotCreateOrderWhenEveryRowIsSkipped() {
        MallOrderImportPlanner.Result result = planner.plan(List.of(
            new MallOrderImportPlanner.InputRow(2, "M2", null, "OTHER", 1, "FA 无此商品/SKU")
        ));

        assertThat(result.orders()).isEmpty();
        assertThat(result.skipped()).hasSize(1);
    }
}

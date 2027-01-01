package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DemoShowcaseCommission {

    private static final long COMMISSION_BASE = 9904260000L;
    private static final long RECOVERY_BASE = 9904261000L;
    private static final long DEDUCTION_BASE = 9904262000L;
    private static final long PAYOUT_BASE = 9904263000L;
    private static final long PAYOUT_ITEM_BASE = 9904264000L;

    private final DemoShowcaseDb db;

    public void seed(DemoShowcaseOrganization.OrgContext org, DemoShowcaseSales.SalesContext sales) {
        LocalDateTime now = LocalDateTime.now();
        Map<Long, Integer> payoutAmounts = new HashMap<>();
        for (DemoShowcaseSales.OrderRef order : sales.orders()) {
            if (order.salespersonId() == null) {
                continue;
            }
            int amountFen = order.code().sku().price().multiply(BigDecimal.valueOf(5))
                .setScale(0, RoundingMode.HALF_UP).intValue();
            boolean paid = !order.returned() && order.reportTime().isBefore(now.minusDays(8))
                && order.code().index() % 17 == 0 && order.salespersonId() != org.staff().get(0);
            if (paid) {
                payoutAmounts.merge(order.salespersonId(), amountFen, Integer::sum);
            }
        }
        for (int i = 0; i < org.staff().size(); i++) {
            long staffId = org.staff().get(i);
            int amount = payoutAmounts.getOrDefault(staffId, 0);
            long payoutId = PAYOUT_BASE + i + 1;
            db.insert("staff_payout_order", payoutId, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "payout_no", String.format("TX990424%06d", i + 1),
                "request_no", String.format("TXREQ990424%06d", i + 1), "salesperson_id", staffId,
                "salesperson_name", DemoShowcaseOrganization.STAFF_NAMES.get(i), "channel", "mock",
                "amount_fen", amount, "status", "SUCCESS", "query_count", 0,
                "request_time", now.minusDays(6), "success_time", now.minusDays(5),
                "operator_id", org.employees().get("finance"), "operator_name", "财务小管家",
                "remark", "演示佣金批次，不包含真实微信转账", "create_time", now.minusDays(6),
                "update_time", now.minusDays(5)));
            db.insert("staff_payout_audit", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "payout_id", payoutId, "action", "CONFIRM_SUCCESS",
                "detail", "演示线下已发放，仅用于界面展示", "operator_id", org.employees().get("finance"),
                "operator_name", "财务小管家", "create_time", now.minusDays(5)));
            db.insert("staff_payout_event", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "event_id", "demo-payout-event-" + i,
                "payout_no", String.format("TX990424%06d", i + 1), "event_type", "PAYOUT_SUCCESS",
                "channel_status", "SUCCESS", "process_status", "PROCESSED",
                "create_time", now.minusDays(5), "update_time", now.minusDays(5)));
        }

        for (DemoShowcaseSales.OrderRef order : sales.orders()) {
            if (order.salespersonId() == null) {
                continue;
            }
            seedCommission(org, order, now);
        }
    }

    private void seedCommission(DemoShowcaseOrganization.OrgContext org, DemoShowcaseSales.OrderRef order,
                                LocalDateTime now) {
        int index = order.code().index();
        long commissionId = COMMISSION_BASE + index;
        int amountFen = order.code().sku().price().multiply(BigDecimal.valueOf(5))
            .setScale(0, RoundingMode.HALF_UP).intValue();
        long payoutId = PAYOUT_BASE + Math.floorMod(index, org.staff().size()) + 1;
        boolean returned = order.returned();
        boolean frozen = !returned && order.salespersonId() == org.staff().get(0);
        boolean paid = !returned && !frozen && order.reportTime().isBefore(now.minusDays(8)) && index % 17 == 0;
        boolean mature = order.reportTime().plusDays(7).isBefore(now);
        String status = returned ? "CANCELLED" : frozen ? "FROZEN" : paid ? "PAID" : mature ? "AVAILABLE" : "PENDING";
        int deducted = returned ? amountFen : 0;
        String reason = returned ? "退货完成，佣金取消并全额追回"
            : frozen ? "存在未解除的售后风险预警" : mature ? null : "收货后 7 天账期内";
        LocalDateTime expected = order.reportTime().plusDays(7);
        LocalDateTime available = "AVAILABLE".equals(status) || "PAID".equals(status) ? expected : null;
        LocalDateTime paidTime = paid ? now.minusDays(5) : null;
        db.insert("staff_commission_record", commissionId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "cycle_id", order.cycleId(), "code_id", order.codeId(),
            "unique_value", order.code().uniqueValue(), "order_id", order.orderId(),
            "order_item_id", order.itemId(), "order_no", order.orderNo(), "return_id", order.returnId(),
            "return_time", order.returnTime(), "salesperson_id", order.salespersonId(),
            "salesperson_name", order.salespersonName(), "merchant_id", order.merchantId(),
            "merchant_name", order.merchantName(), "store_id", order.storeId(),
            "store_name", order.storeName(), "product_code", order.code().sku().productCode(),
            "product_name", order.code().sku().productName(), "color_name", order.code().sku().colorName(),
            "size_name", order.code().sku().sizeName(), "barcode", order.code().sku().barcode(),
            "tag_price", order.code().sku().price(), "rate", new BigDecimal("5.00"),
            "amount_fen", amountFen, "deducted_fen", deducted, "status", status,
            "expected_settle_time", expected, "available_time", available, "status_reason", reason,
            "payout_order_id", paid ? payoutId : null, "paid_time", paidTime,
            "cancel_time", returned ? order.returnTime() : null,
            "cancel_reason", returned ? "售后退货" : null,
            "create_time", order.reportTime(), "update_time", paidTime == null ? now : paidTime));
        if (paid) {
            db.insert("staff_payout_item", PAYOUT_ITEM_BASE + index, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "payout_id", payoutId,
                "commission_id", commissionId, "amount_fen", amountFen, "create_time", now.minusDays(6)));
        }
        if (returned) {
            long recoveryId = RECOVERY_BASE + index;
            db.insert("staff_commission_recovery", recoveryId, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "commission_id", commissionId,
                "cycle_id", order.cycleId(), "salesperson_id", order.salespersonId(),
                "return_id", order.returnId(), "amount_fen", amountFen, "recovered_fen", amountFen,
                "outstanding_fen", 0, "status", "SETTLED", "create_time", order.returnTime(),
                "update_time", order.returnTime().plusHours(1)));
            db.insert("staff_commission_deduction", DEDUCTION_BASE + index, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "recovery_id", recoveryId,
                "commission_id", commissionId, "salesperson_id", order.salespersonId(), "type", "AUTO",
                "amount_fen", amountFen, "request_no", "DEMO-RECOVERY-" + index,
                "remark", "退货后从后续佣金中扣回（演示已结清）",
                "operator_id", null,
                "operator_name", "系统", "create_time", order.returnTime().plusHours(1)));
        }
    }
}

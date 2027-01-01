package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 只清理 990424 的交易和演示记录。
 * 企业、角色、员工、商家、门店、通知/企微配置、支付配置、计费账户和资金流水不在此清理。
 */
@Component
@RequiredArgsConstructor
public class DemoShowcaseCleaner {

    private static final List<String> TABLES = List.of(
        "erp_sync_log",
        "qrcode_payment_event", "qrcode_payment_order", "qrcode_transfer_auth",
        "qrcode_claim_log", "qrcode_scan_log", "qrcode_location_record", "qrcode_add_intent",
        "qrcode_wework_bind", "qrcode_wework_customer", "qrcode_claim_owner_log",
        "qrcode_risk_delivery", "qrcode_risk_action", "qrcode_risk_alert", "qrcode_risk_event",
        "qrcode_code_operation_log", "qrcode_code_cycle",
        "sale_return_code", "sale_order_qrcode", "sale_order_salesperson",
        "sale_return_item", "sale_return_order", "sale_order_item", "sale_order",
        "sale_import_error", "sale_import_batch",
        "staff_commission_deduction", "staff_commission_recovery",
        "staff_payout_item", "staff_payout_event", "staff_payout_audit", "staff_payout_order",
        "staff_commission_record",
        "warehouse_shipment_code", "warehouse_order_exception",
        "warehouse_shipment_item", "warehouse_shipment",
        "mall_order_change_log", "mall_import_row", "mall_order_item", "mall_order",
        "notify_log", "notify_subscribe_quota",
        "qrcode_unique_code", "qrcode_batch_item", "qrcode_batch", "qrcode_prize", "qrcode_activity",
        "qrcode_item_sequence", "sku_barcode", "product_sku", "product"
    );

    private final DemoShowcaseDb db;
    private final DemoFinancialGuard financialGuard;

    public void clear() {
        financialGuard.assertClear();
        for (String table : TABLES) {
            db.update("delete from `" + table + "` where tenant_id = ?", DemoShowcaseDb.TENANT_ID);
        }
    }
}

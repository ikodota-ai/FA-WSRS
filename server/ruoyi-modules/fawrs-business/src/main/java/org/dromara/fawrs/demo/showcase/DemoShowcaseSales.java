package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DemoShowcaseSales {

    private static final long ORDER_BASE = 9904244000L;
    private static final long ORDER_ITEM_BASE = 9904244500L;
    private static final long ORDER_QRCODE_BASE = 9904245000L;
    private static final long CYCLE_BASE = 9904245500L;
    private static final long RETURN_BASE = 9904246000L;
    private static final long RETURN_ITEM_BASE = 9904246500L;
    private static final long RETURN_CODE_BASE = 9904246800L;
    private static final long CUSTOMER_BASE = 9904247000L;
    private static final long BIND_BASE = 9904247500L;
    private static final long INTENT_BASE = 9904248000L;
    private static final long CLAIM_BASE = 9904248500L;
    private static final long PAYMENT_BASE = 9904249000L;
    private static final long SCAN_BASE = 9904249500L;
    private static final long LOCATION_BASE = 9904250000L;
    private static final long RISK_EVENT_BASE = 9904251000L;
    private static final long RISK_ACTION_BASE = 9904252000L;
    private static final long RISK_DELIVERY_BASE = 9904252500L;
    private static final long STAFF_ALERT_ID = 9904253001L;
    private static final long STORE_ALERT_ID = 9904253002L;

    private final DemoShowcaseDb db;

    public SalesContext seed(DemoShowcaseOrganization.OrgContext org, DemoShowcaseCatalog.CatalogContext catalog) {
        LocalDateTime now = LocalDateTime.now();
        List<OrderRef> orders = new ArrayList<>();
        for (DemoShowcaseCatalog.CodeRef code : catalog.codes()) {
            if ("UNREPORTED".equals(code.lifecycle())) {
                continue;
            }
            orders.add(seedOrder(org, code, now));
        }
        seedAbnormalScans(catalog.codes(), now);
        seedRisk(org, orders, now);
        return new SalesContext(orders);
    }

    private OrderRef seedOrder(DemoShowcaseOrganization.OrgContext org, DemoShowcaseCatalog.CodeRef code,
                               LocalDateTime now) {
        int index = code.index();
        long codeId = code.codeId();
        long orderId = ORDER_BASE + index;
        long itemId = ORDER_ITEM_BASE + index;
        long orderQrcodeId = ORDER_QRCODE_BASE + index;
        long cycleId = CYCLE_BASE + index;
        boolean returned = "RETURNED".equals(code.lifecycle());
        boolean warehouse = index >= 120 && index < 132;
        int staffIndex = Math.floorMod(index, org.staff().size());
        long storeId = warehouse ? org.warehouse() : org.stores().get(staffIndex);
        Long merchantId = warehouse ? null : org.merchants().get(staffIndex / 2);
        Long salespersonId = warehouse ? null : org.staff().get(staffIndex);
        String salespersonName = warehouse ? null : DemoShowcaseOrganization.STAFF_NAMES.get(staffIndex);
        String storeName = warehouse ? "供应商直发仓" : storeName(storeId);
        String merchantName = warehouse ? null : merchantName(merchantId);
        LocalDateTime reportTime = now.minusDays(Math.max(0, code.dayOffset()))
            .withHour(10 + Math.floorMod(index, 9)).withMinute(Math.floorMod(index * 7, 60)).withSecond(0);
        String orderNo = String.format("XS990424%08d", 4000 + index);
        String returnNo = returned ? String.format("TH990424%08d", 6000 + index) : null;
        String operatorType = warehouse ? "WAREHOUSE" : "SALESPERSON";
        Long operatorId = warehouse ? org.employees().get("warehouse") : salespersonId;
        String operatorName = warehouse ? "仓管小王" : salespersonName;

        db.insert("sale_order", orderId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "store_id", storeId,
            "warehouse_id", warehouse ? org.warehouse() : null, "merchant_id", merchantId,
            "order_no", orderNo, "request_id", "DEMO-ORDER-REQ-" + index,
            "status", returned ? "returned" : "submitted", "source", "scan",
            "business_channel", warehouse ? "WAREHOUSE" : "STORE",
            "report_channel", warehouse ? "WAREHOUSE_H5" : "STORE_MINIAPP",
            "report_operator_type", operatorType, "report_operator_id", operatorId,
            "report_operator_name", operatorName, "total_qty", 1,
            "total_amount", code.sku().price(), "returned_qty", returned ? 1 : 0,
            "biz_date", reportTime.toLocalDate(), "erp_sync_status", "none",
            "remark", warehouse ? "商城订单仓库发货扫码" : "顾客买单后店员扫码上报",
            "create_time", reportTime, "update_time", returned ? reportTime.plusDays(2) : reportTime));
        db.insert("sale_order_item", itemId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", orderId, "sku_id", code.sku().skuId(),
            "barcode", code.sku().barcode(), "product_code", code.sku().productCode(),
            "product_name", code.sku().productName(), "color_name", code.sku().colorName(),
            "size_name", code.sku().sizeName(), "qty", 1, "returned_qty", returned ? 1 : 0,
            "unit_price", code.sku().price(), "amount", code.sku().price()));
        db.insert("sale_order_qrcode", orderQrcodeId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", orderId, "item_id", itemId,
            "code_id", codeId, "unique_value", code.uniqueValue(), "create_time", reportTime));
        if (salespersonId != null) {
            db.insert("sale_order_salesperson", null, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", orderId,
                "salesperson_id", salespersonId, "salesperson_name", salespersonName));
        }

        Long returnId = returned ? RETURN_BASE + index : null;
        LocalDateTime returnTime = returned ? reportTime.plusDays(2) : null;
        String cycleStatus = returned ? "RETURNED" : "CLAIMED".equals(code.lifecycle()) ? "CLAIMED" : "REPORTED";
        String rewardOutcome = "CLAIMED".equals(code.lifecycle()) || returned ? "SUCCESS" : "NONE";
        db.insert("qrcode_code_cycle", cycleId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", codeId, "cycle_no", 1,
            "order_id", orderId, "order_item_id", itemId, "order_qrcode_id", orderQrcodeId,
            "status", cycleStatus, "reward_outcome", rewardOutcome,
            "report_salesperson_id", salespersonId, "report_merchant_id", merchantId,
            "report_store_id", storeId, "report_operator_type", operatorType,
            "report_operator_id", operatorId, "report_operator_name", operatorName,
            "report_time", reportTime, "return_id", returnId, "return_order_no", returnNo,
            "return_time", returnTime, "baseline_flag", "0",
            "create_time", reportTime, "update_time", returnTime == null ? reportTime : returnTime));

        db.update("update qrcode_unique_code set current_cycle_id = ?, report_order_no = ?, "
                + "report_merchant_id = ?, report_store_id = ?, report_operator_type = ?, "
                + "report_operator_id = ?, report_operator_name = ?, claim_salesperson_id = ?, "
                + "claim_owner_source = ?, report_time = ?, return_time = ?, return_order_no = ? where id = ?",
            cycleId, orderNo, merchantId, storeId, operatorType, operatorId, operatorName, salespersonId,
            salespersonId == null ? "WAREHOUSE" : "REPORTING_STAFF", reportTime, returnTime, returnNo, codeId);

        seedScan(code, cycleId, reportTime, warehouse);
        if ("CLAIMED".equals(code.lifecycle()) || returned) {
            seedClaim(code, cycleId, org, salespersonId, reportTime.plusMinutes(4 + Math.floorMod(index, 12)));
        } else if (index % 3 == 0) {
            seedAddIntent(code, cycleId, null, reportTime.plusMinutes(2), false, index);
        }
        if (returned) {
            seedReturn(code, orderId, itemId, cycleId, returnId, returnNo, reportTime, returnTime,
                operatorType, operatorId, operatorName);
        }
        return new OrderRef(orderId, itemId, orderQrcodeId, cycleId, returnId, codeId, code, storeId,
            storeName, merchantId, merchantName, salespersonId, salespersonName, orderNo, reportTime,
            returnTime, warehouse, returnNo);
    }

    private void seedScan(DemoShowcaseCatalog.CodeRef code, long cycleId, LocalDateTime reportTime,
                          boolean warehouse) {
        long scanId = SCAN_BASE + code.index();
        db.insert("qrcode_scan_log", scanId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
            "unique_value", code.uniqueValue(), "raw_value",
            "https://fawrs.lanaoboxiang.com/h5/#/pages/qrcode/landing?code=" + code.uniqueValue(),
            "scene", warehouse ? "warehouse_ship" : "store_report", "result", "normal",
            "scanner_type", warehouse ? "WAREHOUSE" : "SALESPERSON", "scanner_id", "demo-scanner",
            "ip", "127.0.0.1", "user_agent", "FA-WSRS-Demo/1.0", "create_time", reportTime));
    }

    private void seedClaim(DemoShowcaseCatalog.CodeRef code, long cycleId,
                           DemoShowcaseOrganization.OrgContext org, Long salespersonId,
                           LocalDateTime claimTime) {
        int index = code.index();
        long customerId = CUSTOMER_BASE + index;
        long bindId = BIND_BASE + index;
        long intentId = INTENT_BASE + index;
        long claimId = CLAIM_BASE + index;
        long paymentId = PAYMENT_BASE + index;
        String externalUser = String.format("wm_demo_customer_%04d", index);
        String hash = hash(index);
        String prizeName = prizeName(code.prizeId());
        seedAddIntent(code, cycleId, externalUser, claimTime.minusMinutes(8), true, index);
        db.insert("qrcode_wework_customer", customerId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "external_userid", externalUser,
            "external_userid_hash", hash, "nickname", "演示顾客" + (index % 20 + 1),
            "remark", "仅用于演示的虚构身份", "contact_userid", salespersonId == null ? null : "demo_staff",
            "relation_status", "FOLLOWED", "first_bind_time", claimTime.minusMinutes(6),
            "last_seen_time", claimTime, "create_time", claimTime.minusMinutes(6), "update_time", claimTime));
        db.insert("qrcode_wework_bind", bindId, DemoShowcaseDb.row(
            "customer_id", customerId, "intent_id", intentId, "tenant_id", DemoShowcaseDb.TENANT_ID,
            "code_id", code.codeId(), "unique_value", code.uniqueValue(),
            "external_userid", externalUser, "external_userid_hash", hash,
            "bind_source", "CLAIM_INTENT", "verified", "1",
            "contact_userid", salespersonId == null ? null : "demo_staff",
            "create_time", claimTime.minusMinutes(6), "last_seen_time", claimTime));
        db.insert("qrcode_claim_log", claimId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
            "bind_id", bindId, "customer_id", customerId, "claim_salesperson_id", salespersonId,
            "wecom_staff_result", salespersonId == null ? "WAREHOUSE_ONLY" : "FOLLOWED_CURRENT_STAFF",
            "external_userid_hash", hash, "unique_value", code.uniqueValue(),
            "activity_id", code.activityId(), "external_userid", externalUser,
            "amount_fen", code.amountFen(), "prize_id", code.prizeId(), "prize_name", prizeName,
            "channel", "mock", "status", "0", "success_uk", code.uniqueValue(),
            "create_time", claimTime));
        String billNo = String.format("DEMO%012d", paymentId);
        db.insert("qrcode_payment_order", paymentId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
            "unique_value", code.uniqueValue(), "activity_id", code.activityId(), "bind_id", bindId,
            "user_hash", hash, "mch_billno", billNo, "amount_fen", code.amountFen(),
            "prize_id", code.prizeId(), "prize_name", prizeName, "channel", "mock",
            "channel_status", "SUCCESS", "customer_id", customerId, "status", "SUCCESS",
            "query_count", 0, "request_time", claimTime, "success_time", claimTime.plusMinutes(1),
            "create_time", claimTime, "update_time", claimTime.plusMinutes(1)));
        db.update("update qrcode_unique_code set claim_user = ?, claim_time = ?, claim_amount = ?, "
                + "claim_bind_id = ?, claim_inflight_no = null where id = ?",
            externalUser, claimTime, code.amountFen(), bindId, code.codeId());
        db.insert("qrcode_scan_log", SCAN_BASE + 200 + index, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
            "customer_id", customerId, "unique_value", code.uniqueValue(),
            "raw_value", code.uniqueValue(), "scene", "claim", "result", "normal",
            "scanner_type", "CUSTOMER_WECHAT", "scanner_id", hash, "ip", "127.0.0.1",
            "user_agent", "MicroMessenger/Demo", "create_time", claimTime));
        if (index % 4 != 0) {
            boolean authorized = index % 7 != 0;
            db.insert("qrcode_location_record", LOCATION_BASE + index, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
                "activity_id", code.activityId(), "bind_id", bindId, "customer_id", customerId,
                "scan_log_id", SCAN_BASE + 200 + index, "purpose", "CLAIM",
                "status", authorized ? "AUTHORIZED" : "DENIED",
                "latitude", authorized ? new BigDecimal("30." + (600 + index)) : null,
                "longitude", authorized ? new BigDecimal("104." + (600 + index)) : null,
                "accuracy_m", authorized ? 35 + index % 80 : null, "location_time", claimTime,
                "ip", "127.0.0.1", "user_agent", "MicroMessenger/Demo",
                "fail_reason", authorized ? null : "用户拒绝定位授权", "create_time", claimTime));
        }
    }

    private void seedAddIntent(DemoShowcaseCatalog.CodeRef code, long cycleId, String externalUser,
                               LocalDateTime createTime, boolean added, int index) {
        long intentId = INTENT_BASE + index;
        db.insert("qrcode_add_intent", intentId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
            "claim_salesperson_id", null, "unique_value", code.uniqueValue(),
            "state_hash", hash(10000 + index), "status", added ? "ADDED" : "EXPIRED",
            "config_id", "demo-contact", "qr_url", "https://example.invalid/demo-contact-qr.png",
            "external_userid", externalUser, "expire_time", createTime.plusHours(2),
            "added_time", added ? createTime.plusMinutes(5) : null, "create_time", createTime));
    }

    private void seedReturn(DemoShowcaseCatalog.CodeRef code, long orderId, long itemId, long cycleId,
                            long returnId, String returnNo, LocalDateTime reportTime,
                            LocalDateTime returnTime, String operatorType, Long operatorId,
                            String operatorName) {
        int index = code.index();
        long returnItemId = RETURN_ITEM_BASE + index;
        db.insert("sale_return_order", returnId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", orderId, "return_no", returnNo,
            "request_id", "DEMO-RETURN-REQ-" + index, "type", "partial", "total_qty", 1,
            "total_amount", code.sku().price(), "reason", "顾客退货，仓库验回且吊牌完整",
            "operator_type", operatorType, "operator_id", operatorId, "operator_name", operatorName,
            "erp_sync_status", "none", "create_time", returnTime));
        db.insert("sale_return_item", returnItemId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "return_id", returnId, "order_item_id", itemId,
            "sku_id", code.sku().skuId(), "barcode", code.sku().barcode(),
            "product_code", code.sku().productCode(), "product_name", code.sku().productName(),
            "color_name", code.sku().colorName(), "size_name", code.sku().sizeName(),
            "qty", 1, "amount", code.sku().price()));
        db.insert("sale_return_code", RETURN_CODE_BASE + index, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "return_id", returnId, "return_item_id", returnItemId,
            "order_id", orderId, "order_item_id", itemId, "code_id", code.codeId(), "cycle_id", cycleId,
            "unique_value", code.uniqueValue(), "create_time", returnTime));
        db.insert("qrcode_code_operation_log", null, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(), "cycle_id", cycleId,
            "action", "RETURN_REACTIVATE", "reason", "退货入库后重新激活，可进入下一次销售周期",
            "operator_id", operatorId, "operator_name", operatorName, "create_time", returnTime));
    }

    private void seedAbnormalScans(List<DemoShowcaseCatalog.CodeRef> codes, LocalDateTime now) {
        int row = 0;
        for (DemoShowcaseCatalog.CodeRef code : codes) {
            if (!"UNREPORTED".equals(code.lifecycle()) || Math.floorMod(code.index(), 13) != 0) {
                continue;
            }
            db.insert("qrcode_scan_log", SCAN_BASE + 400 + row++, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", code.codeId(),
                "unique_value", code.uniqueValue(), "raw_value", code.uniqueValue() + "-tampered",
                "scene", "claim", "result", "abnormal", "reason", "防伪签名校验失败",
                "scanner_type", "ANONYMOUS", "scanner_id", "demo-abnormal", "ip", "127.0.0.1",
                "user_agent", "MicroMessenger/Demo", "create_time", now.minusHours(row * 3L)));
        }
    }

    private void seedRisk(DemoShowcaseOrganization.OrgContext org, List<OrderRef> orders, LocalDateTime now) {
        List<OrderRef> returned = orders.stream().filter(OrderRef::returned).toList();
        for (int i = 0; i < returned.size(); i++) {
            OrderRef order = returned.get(i);
            long eventId = RISK_EVENT_BASE + i;
            Long staffAlert = i < 4 ? STAFF_ALERT_ID : null;
            Long storeAlert = i >= 4 && i < 7 ? STORE_ALERT_ID : null;
            db.insert("qrcode_risk_event", eventId, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "code_id", order.codeId(),
                "cycle_id", order.cycleId(), "unique_value", order.code().uniqueValue(),
                "staff_id", order.salespersonId(), "staff_name", order.salespersonName(),
                "merchant_id", order.merchantId(), "merchant_name", order.merchantName(),
                "store_id", order.storeId(), "store_name", order.storeName(),
                "order_id", order.orderId(), "order_no", order.orderNo(),
                "return_id", order.returnId(), "return_no", order.returnNo(),
                "reward_amount_fen", order.code().amountFen(), "occurred_time", order.returnTime(),
                "staff_alert_id", staffAlert, "store_alert_id", storeAlert,
                "create_time", order.returnTime()));
        }
        LocalDateTime windowStart = now.minusDays(20);
        db.insert("qrcode_risk_alert", STAFF_ALERT_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "type", "STAFF",
            "target_id", org.staff().get(0), "target_name", DemoShowcaseOrganization.STAFF_NAMES.get(0),
            "status", "OPEN", "open_key", "STAFF:" + org.staff().get(0) + ":30D",
            "threshold_count", 2, "trigger_count", 4, "window_start", windowStart,
            "actions", "NOTIFY,FREEZE_STAFF_COMMISSION", "notify_channels", "IN_APP,WECOM",
            "first_notify_time", now.minusDays(2), "last_notify_time", now.minusHours(5),
            "create_time", now.minusDays(2), "update_time", now.minusHours(5)));
        db.insert("qrcode_risk_alert", STORE_ALERT_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "type", "STORE", "target_id", org.stores().get(1),
            "target_name", storeName(org.stores().get(1)), "status", "RELEASED",
            "open_key", "STORE:" + org.stores().get(1) + ":30D", "threshold_count", 5,
            "trigger_count", 3, "window_start", windowStart, "actions", "NOTIFY",
            "notify_channels", "IN_APP", "first_notify_time", now.minusDays(9),
            "last_notify_time", now.minusDays(8), "read_time", now.minusDays(8),
            "release_time", now.minusDays(7), "release_reason", "门店核实为正常退换货，解除预警",
            "release_source", "H5", "release_operator_id", org.employees().get("ops"),
            "release_operator_name", "运营小助手", "release_ip", "127.0.0.1",
            "create_time", now.minusDays(9), "update_time", now.minusDays(7)));
        db.insert("qrcode_risk_action", RISK_ACTION_BASE + 1, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "alert_id", STAFF_ALERT_ID, "action", "NOTIFY",
            "detail", "已通知企业负责人和运营", "operator_type", "SYSTEM",
            "operator_name", "风险监测", "create_time", now.minusDays(2)));
        db.insert("qrcode_risk_action", RISK_ACTION_BASE + 2, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "alert_id", STAFF_ALERT_ID,
            "action", "FREEZE_STAFF_COMMISSION", "detail", "预警期间佣金暂缓结算",
            "operator_type", "SYSTEM", "operator_name", "风险监测", "create_time", now.minusDays(2)));
        db.insert("qrcode_risk_action", RISK_ACTION_BASE + 3, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "alert_id", STORE_ALERT_ID, "action", "RELEASE",
            "detail", "核实正常退货后解除", "operator_type", "EMPLOYEE",
            "operator_id", org.employees().get("ops"), "operator_name", "运营小助手",
            "ip", "127.0.0.1", "create_time", now.minusDays(7)));
        db.insert("qrcode_risk_delivery", RISK_DELIVERY_BASE + 1, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "alert_id", STAFF_ALERT_ID,
            "recipient_id", org.employees().get("ops"), "channel", "IN_APP", "target", "运营小助手",
            "status", "0", "create_time", now.minusDays(2)));
        db.insert("qrcode_risk_delivery", RISK_DELIVERY_BASE + 2, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "alert_id", STAFF_ALERT_ID,
            "recipient_id", org.employees().get("ops"), "channel", "WECOM", "target", "demo-ops",
            "status", "1", "error", "演示环境未连接真实企微，不影响站内预警",
            "create_time", now.minusDays(2)));
    }

    private String storeName(long storeId) {
        return db.queryForString("select name from store where id = ?", storeId);
    }

    private String merchantName(Long merchantId) {
        if (merchantId == null) {
            return null;
        }
        return db.queryForString("select name from merchant where id = ?", merchantId);
    }

    private String prizeName(long prizeId) {
        if (prizeId == DemoShowcaseCatalog.HIGH_PRIZE_ID) {
            return "199 元锦鲤大奖";
        }
        if (prizeId == DemoShowcaseCatalog.FALLBACK_PRIZE_ID) {
            return "保底 1 元红包";
        }
        if (prizeId == DemoShowcaseCatalog.FINISHED_PRIZE_ID) {
            return "历史随机红包";
        }
        return "幸运现金红包";
    }

    private String hash(int seed) {
        return String.format("%064x", 0x5eed0000L + seed);
    }

    public record SalesContext(List<OrderRef> orders) {
    }

    public record OrderRef(long orderId, long itemId, long orderQrcodeId, long cycleId, Long returnId,
                           long codeId, DemoShowcaseCatalog.CodeRef code, long storeId, String storeName,
                           Long merchantId, String merchantName, Long salespersonId, String salespersonName,
                           String orderNo, LocalDateTime reportTime, LocalDateTime returnTime,
                           boolean warehouse, String returnNo) {
        public boolean returned() {
            return returnId != null && returnId > 0;
        }
    }
}

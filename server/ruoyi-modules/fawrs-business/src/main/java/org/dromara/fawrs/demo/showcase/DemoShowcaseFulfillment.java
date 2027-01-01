package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DemoShowcaseFulfillment {

    private static final long IMPORT_BATCH_ID = 9904280001L;
    private static final long MALL_ORDER_BASE = 9904281000L;
    private static final long MALL_ITEM_BASE = 9904282000L;
    private static final long SHIPMENT_BASE = 9904283000L;
    private static final long SHIPMENT_ITEM_BASE = 9904284000L;
    private static final long SHIPMENT_CODE_BASE = 9904285000L;
    private static final long IMPORT_ROW_BASE = 9904286000L;
    private static final long CHANGE_LOG_BASE = 9904287000L;
    private static final long EXCEPTION_BASE = 9904288000L;

    private final DemoShowcaseDb db;

    public void seed(DemoShowcaseOrganization.OrgContext org, DemoShowcaseSales.SalesContext sales) {
        List<DemoShowcaseSales.OrderRef> warehouseOrders = sales.orders().stream()
            .filter(DemoShowcaseSales.OrderRef::warehouse).toList();
        LocalDateTime now = LocalDateTime.now();
        db.insert("sale_import_batch", IMPORT_BATCH_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "batch_no", "DEMO-MALL-" + IMPORT_BATCH_ID,
            "file_name", "demo-mall-orders.xlsx", "status", "SUCCESS", "total_rows",
            warehouseOrders.size() + 2, "order_count", warehouseOrders.size(), "duplicate_count", 0,
            "error_count", 1, "skipped_rows", 1, "skipped_quantity", 1,
            "error_message", "1 行缺少可匹配 SKU，已跳过；不影响其他订单",
            "operator_id", org.employees().get("warehouse"), "operator_name", "仓管小王",
            "create_time", now.minusDays(12), "update_time", now.minusDays(12)));

        int rowNo = 1;
        for (DemoShowcaseSales.OrderRef order : warehouseOrders) {
            seedShipment(org, order, rowNo++, now);
        }
        db.insert("mall_import_row", IMPORT_ROW_BASE + 999, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "batch_id", IMPORT_BATCH_ID, "row_no", rowNo,
            "external_order_no", "DEMO-UNKNOWN-SKU", "raw_product_code", "UNKNOWN-DEMO",
            "raw_color_name", "未知色", "raw_size_name", "30", "raw_qty", 1,
            "raw_content", "{\"productCode\":\"UNKNOWN-DEMO\"}", "result_status", "SKIPPED_NO_SKU",
            "message", "商品库中不存在该货号，已跳过", "create_time", now.minusDays(12)));

        if (!sales.orders().isEmpty()) {
            DemoShowcaseCatalog.SkuRef sku = sales.orders().get(0).code().sku();
            long pendingId = MALL_ORDER_BASE + 900;
            db.insert("mall_order", pendingId, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "external_mch_id", "DEMO-MCH-001",
                "external_order_no", "SC990424PENDING", "external_sale_time", now.minusHours(3),
                "status", "PENDING", "source_batch_id", IMPORT_BATCH_ID,
                "content_hash", hash(999), "version", 0, "create_by", org.employees().get("warehouse"),
                "create_time", now.minusHours(3), "update_time", now.minusHours(3)));
            db.insert("mall_order_item", MALL_ITEM_BASE + 900, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", pendingId, "source_row_no", rowNo + 1,
                "sku_id", sku.skuId(), "barcode", sku.barcode(), "product_code", sku.productCode(),
                "product_name", sku.productName(), "color_name", sku.colorName(), "size_name", sku.sizeName(),
                "unit_price", sku.price(), "ordered_qty", 2, "shipped_qty", 0,
                "create_time", now.minusHours(3), "update_time", now.minusHours(3)));
        }
    }

    private void seedShipment(DemoShowcaseOrganization.OrgContext org, DemoShowcaseSales.OrderRef order,
                              int rowNo, LocalDateTime now) {
        int index = order.code().index();
        long mallOrderId = MALL_ORDER_BASE + index;
        long mallItemId = MALL_ITEM_BASE + index;
        long shipmentId = SHIPMENT_BASE + index;
        long shipmentItemId = SHIPMENT_ITEM_BASE + index;
        LocalDateTime externalSaleTime = order.reportTime().minusHours(2);
        String externalOrderNo = String.format("SC990424%08d", index);
        db.insert("mall_order", mallOrderId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "external_mch_id", "DEMO-MCH-001",
            "external_order_no", externalOrderNo, "external_sale_time", externalSaleTime,
            "status", "SHIPPED", "source_batch_id", IMPORT_BATCH_ID, "content_hash", hash(index),
            "version", 1, "create_by", org.employees().get("warehouse"),
            "create_time", externalSaleTime.plusMinutes(20), "update_by", org.employees().get("warehouse"),
            "update_time", order.reportTime()));
        db.insert("mall_order_item", mallItemId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", mallOrderId, "source_row_no", rowNo,
            "sku_id", order.code().sku().skuId(), "barcode", order.code().sku().barcode(),
            "product_code", order.code().sku().productCode(), "product_name", order.code().sku().productName(),
            "color_name", order.code().sku().colorName(), "size_name", order.code().sku().sizeName(),
            "unit_price", order.code().sku().price(), "ordered_qty", 1, "shipped_qty", 1,
            "create_time", externalSaleTime.plusMinutes(20), "update_time", order.reportTime()));
        db.insert("mall_import_row", IMPORT_ROW_BASE + index, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "batch_id", IMPORT_BATCH_ID, "row_no", rowNo,
            "external_order_no", externalOrderNo, "raw_product_code", order.code().sku().productCode(),
            "raw_color_name", order.code().sku().colorName(), "raw_size_name", order.code().sku().sizeName(),
            "raw_barcode", order.code().sku().barcode(), "raw_qty", 1,
            "raw_content", "{\"orderNo\":\"" + externalOrderNo + "\"}", "result_status", "IMPORTED",
            "sku_id", order.code().sku().skuId(), "message", "已匹配 SKU，等待仓库扫码发货",
            "reprocessed_time", externalSaleTime.plusMinutes(25),
            "reprocessed_by", org.employees().get("warehouse"),
            "create_time", externalSaleTime.plusMinutes(20)));
        db.insert("warehouse_shipment", shipmentId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "shipment_no", String.format("FH990424%08d", index),
            "warehouse_id", org.warehouse(), "mall_order_id", mallOrderId, "sale_order_id", order.orderId(),
            "ship_type", "MALL_ORDER", "request_id", "DEMO-SHIP-REQ-" + index,
            "operator_type", "EMPLOYEE", "operator_id", org.employees().get("warehouse"),
            "operator_name", "仓管小王", "status", "CONFIRMED",
            "remark", "拣货扫码暂存后统一确认发货", "create_time", order.reportTime().minusMinutes(18),
            "confirm_time", order.reportTime()));
        db.insert("warehouse_shipment_item", shipmentItemId, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "shipment_id", shipmentId,
            "mall_order_item_id", mallItemId, "sku_id", order.code().sku().skuId(),
            "barcode", order.code().sku().barcode(), "product_code", order.code().sku().productCode(),
            "product_name", order.code().sku().productName(), "color_name", order.code().sku().colorName(),
            "size_name", order.code().sku().sizeName(), "qty", 1, "exception_qty", 0));
        boolean mismatch = index == 121;
        db.insert("warehouse_shipment_code", SHIPMENT_CODE_BASE + index, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "shipment_id", shipmentId,
            "shipment_item_id", shipmentItemId, "order_id", order.orderId(),
            "order_item_id", order.itemId(), "code_id", order.codeId(), "cycle_id", order.cycleId(),
            "unique_value", order.code().uniqueValue(), "exception_flag", mismatch ? "1" : "0",
            "create_time", order.reportTime().minusMinutes(5)));
        db.update("update sale_order set mall_order_id = ?, warehouse_shipment_id = ? where id = ?",
            mallOrderId, shipmentId, order.orderId());
        if (rowNo % 4 == 0) {
            db.insert("mall_order_change_log", CHANGE_LOG_BASE + index, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", mallOrderId,
                "order_item_id", mallItemId, "before_qty", 2, "after_qty", 1,
                "reason", "顾客在商城客服处修改购买数量", "operator_id", org.employees().get("ops"),
                "operator_name", "运营小助手", "create_time", externalSaleTime.plusMinutes(10)));
        }
        if (mismatch) {
            db.insert("warehouse_order_exception", EXCEPTION_BASE + index, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "order_id", mallOrderId, "shipment_id", shipmentId,
                "code_id", order.codeId(), "exception_type", "SKU_MISMATCH",
                "expected_sku_id", order.code().sku().skuId(), "actual_sku_id", order.code().sku().skuId() + 1,
                "reason", "扫码提示颜色/尺码不一致，仓管复核后确认吊牌录入有误，已人工放行并修正商品资料",
                "operator_id", org.employees().get("warehouse"), "operator_name", "仓管小王",
                "create_time", order.reportTime().minusMinutes(4)));
        }
    }

    private String hash(int seed) {
        return String.format("%064x", 0x6a000000L + seed);
    }
}

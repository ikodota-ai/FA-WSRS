package org.dromara.fawrs.demo.showcase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DemoShowcaseCatalog {

    public static final long ACTIVE_ACTIVITY_ID = 9904242001L;
    public static final long FINISHED_ACTIVITY_ID = 9904242002L;
    public static final long ACTIVE_BATCH_ID = 9904242101L;
    public static final long FINISHED_BATCH_ID = 9904242102L;
    public static final long RANDOM_PRIZE_ID = 9904242301L;
    public static final long HIGH_PRIZE_ID = 9904242302L;
    public static final long FALLBACK_PRIZE_ID = 9904242303L;
    public static final long FINISHED_PRIZE_ID = 9904242304L;

    private static final String[] PRODUCT_NAMES = {
        "云柔跑鞋", "轻潮板鞋", "童趣运动鞋", "暖阳棉鞋",
        "清风网鞋", "星芒休闲鞋", "山野户外鞋", "云朵学步鞋"
    };
    private static final String[] COLORS = {"曜石黑", "云朵白", "深海蓝", "樱花粉"};
    private static final String[] SIZES = {"26", "27", "28", "29"};

    private final DemoShowcaseDb db;

    public CatalogContext seed() {
        LocalDateTime now = LocalDateTime.now();
        List<SkuRef> skus = seedProducts(now);
        seedActivities(now);
        List<CodeRef> codes = seedCodes(skus, now);
        seedBatchItems(skus, codes, now);
        updatePrizeOccupancy(codes);
        ensurePrintTemplate(now);
        return new CatalogContext(skus, codes);
    }

    private List<SkuRef> seedProducts(LocalDateTime now) {
        List<SkuRef> result = new ArrayList<>();
        for (int p = 0; p < PRODUCT_NAMES.length; p++) {
            long productId = 9904241001L + p;
            String productCode = String.format("DEMO2710%04d", p + 1);
            BigDecimal price = BigDecimal.valueOf(199 + p * 20L);
            db.insert("product", productId, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "code", productCode, "name", PRODUCT_NAMES[p],
                "category", "童鞋", "subcategory", p % 2 == 0 ? "运动鞋" : "休闲鞋",
                "brand", "云步童鞋", "year", "2026", "season", p < 4 ? "秋冬" : "春夏",
                "series", "云步演示系列", "wave", "W" + (p + 1), "gender", "中性",
                "fabric", p % 2 == 0 ? "飞织+橡胶底" : "超纤+防滑底",
                "supplier", "演示供应商", "retail_price", price, "source", "manual", "status", "0",
                "remark", "990424 演示商品", "create_time", now.minusDays(45), "update_time", now));
            for (int s = 0; s < 4; s++) {
                int skuIndex = p * 4 + s;
                long skuId = 9904241101L + skuIndex;
                long barcodeId = 9904241201L + skuIndex;
                String barcode = String.format("697990424%04d", skuIndex + 1);
                String color = COLORS[s];
                String size = SIZES[s];
                String skuCode = productCode + "-" + String.format("C%02d", s + 1) + "-" + size;
                db.insert("product_sku", skuId, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID, "product_id", productId,
                    "color_code", String.format("C%02d", s + 1), "color_name", color,
                    "size_code", size, "size_name", size, "sku_code", skuCode,
                    "status", "0", "create_time", now.minusDays(45)));
                db.insert("sku_barcode", barcodeId, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID, "sku_id", skuId, "barcode", barcode,
                    "barcode_type", "ean13", "is_primary", "1", "create_time", now.minusDays(45)));
                result.add(new SkuRef(productId, productCode, PRODUCT_NAMES[p], price,
                    skuId, color, size, barcode));
            }
        }
        return result;
    }

    private void seedActivities(LocalDateTime now) {
        db.insert("qrcode_activity", ACTIVE_ACTIVITY_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "name", "秋冬新品扫码领现金（演示）", "status", "1",
            "claim_enabled", "1", "wecom_staff_check", "0", "location_policy", "BEST_EFFORT",
            "mall_mode", "OFF", "claim_start_time", now.minusDays(20), "claim_end_time", now.plusDays(40),
            "reward_rule", "{\"type\":\"pool\",\"quantityMode\":\"auto\"}", "per_user_limit", 0,
            "budget_limit_fen", 500000, "budget_used_fen", 0,
            "trace_config", "{\"brand\":true,\"merchant\":true,\"store\":true,\"reportTime\":true}",
            "remark", "大部分 1-2 元，少量 199 元，奖品耗尽后保底 1 元",
            "create_by", 1, "create_time", now.minusDays(25), "update_time", now, "del_flag", "0"));
        db.insert("qrcode_activity", FINISHED_ACTIVITY_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "name", "中秋上市首批溯源活动（历史演示）", "status", "3",
            "claim_enabled", "1", "wecom_staff_check", "0", "location_policy", "DISABLED",
            "mall_mode", "OFF", "claim_start_time", now.minusDays(70), "claim_end_time", now.minusDays(30),
            "reward_rule", "{\"type\":\"pool\",\"quantityMode\":\"auto\"}", "per_user_limit", 0,
            "budget_limit_fen", 100000, "budget_used_fen", 3000,
            "trace_config", "{\"brand\":true,\"merchant\":true,\"store\":true,\"reportTime\":true}",
            "remark", "已结束的历史活动", "create_by", 1, "create_time", now.minusDays(75),
            "update_time", now.minusDays(30), "del_flag", "0"));

        db.insert("qrcode_prize", RANDOM_PRIZE_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "activity_id", ACTIVE_ACTIVITY_ID,
            "name", "幸运现金红包", "amount_type", "random", "min_fen", 100, "max_fen", 200,
            "probability_bp", 8500, "total_qty", 90, "occupied_qty", 0, "is_fallback", "0",
            "status", "0", "sort_no", 10, "create_time", now, "update_time", now));
        db.insert("qrcode_prize", HIGH_PRIZE_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "activity_id", ACTIVE_ACTIVITY_ID,
            "name", "199 元锦鲤大奖", "amount_type", "fixed", "amount_fen", 19900,
            "probability_bp", 100, "total_qty", 2, "occupied_qty", 0, "is_fallback", "0",
            "status", "0", "sort_no", 20, "create_time", now, "update_time", now));
        db.insert("qrcode_prize", FALLBACK_PRIZE_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "activity_id", ACTIVE_ACTIVITY_ID,
            "name", "保底 1 元红包", "amount_type", "fixed", "amount_fen", 100,
            "probability_bp", 1400, "total_qty", 28, "occupied_qty", 0, "is_fallback", "1",
            "status", "0", "sort_no", 99, "create_time", now, "update_time", now));
        db.insert("qrcode_prize", FINISHED_PRIZE_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "activity_id", FINISHED_ACTIVITY_ID,
            "name", "历史随机红包", "amount_type", "random", "min_fen", 100, "max_fen", 300,
            "probability_bp", 10000, "total_qty", 60, "occupied_qty", 0, "is_fallback", "1",
            "status", "0", "sort_no", 10, "create_time", now.minusDays(75), "update_time", now));

        db.insert("qrcode_batch", ACTIVE_BATCH_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "activity_id", ACTIVE_ACTIVITY_ID,
            "batch_name", "2026 秋冬首批 120 枚", "source_file", "demo-aw-01.xlsx",
            "generate_mode", "sku", "trace_enabled", "1", "item_enabled", "0",
            "total_rows", 32, "total_quantity", 120, "success_rows", 32, "fail_rows", 0,
            "create_by", 1, "create_time", now.minusDays(22)));
        db.insert("qrcode_batch", FINISHED_BATCH_ID, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "activity_id", FINISHED_ACTIVITY_ID,
            "batch_name", "2026 中秋历史批次 60 枚", "source_file", "demo-mid-autumn.xlsx",
            "generate_mode", "sku", "trace_enabled", "1", "item_enabled", "0",
            "total_rows", 32, "total_quantity", 60, "success_rows", 32, "fail_rows", 0,
            "create_by", 1, "create_time", now.minusDays(72)));
    }

    private List<CodeRef> seedCodes(List<SkuRef> skus, LocalDateTime now) {
        List<CodeRef> codes = new ArrayList<>();
        for (int i = 0; i < 180; i++) {
            SkuRef sku = skus.get(i % skus.size());
            boolean active = i < 120;
            long activityId = active ? ACTIVE_ACTIVITY_ID : FINISHED_ACTIVITY_ID;
            long batchId = active ? ACTIVE_BATCH_ID : FINISHED_BATCH_ID;
            String lifecycle;
            if (i < 40) {
                lifecycle = "UNREPORTED";
            } else if (i < 80) {
                lifecycle = "REPORTED";
            } else if (i < 110) {
                lifecycle = "CLAIMED";
            } else if (i < 120) {
                lifecycle = "RETURNED";
            } else if (i < 150) {
                lifecycle = "CLAIMED";
            } else if (i < 165) {
                lifecycle = "REPORTED";
            } else {
                lifecycle = "UNREPORTED";
            }
            long codeId = 9904243001L + i;
            String uniqueValue = String.format("DEMO990424%010d", 300000 + i);
            int dayOffset = Math.min(28, i % 28);
            db.insert("qrcode_unique_code", codeId, DemoShowcaseDb.row(
                "tenant_id", DemoShowcaseDb.TENANT_ID, "unique_value", uniqueValue,
                "barcode", sku.barcode(), "product_id", sku.productId(), "sku_id", sku.skuId(),
                "seq_num", (long) i + 1, "seq_len", 10,
                "activity_id", activityId, "batch_id", batchId,
                "status", "CLAIMED".equals(lifecycle) ? "2" : "REPORTED".equals(lifecycle) ? "1" : "0",
                "return_flag", "RETURNED".equals(lifecycle) ? "1" : "0",
                "create_time", now.minusDays(dayOffset + 20), "update_time", now.minusDays(dayOffset)));
            codes.add(new CodeRef(codeId, uniqueValue, sku, activityId, batchId, lifecycle, dayOffset, i));
        }
        return codes;
    }

    private void seedBatchItems(List<SkuRef> skus, List<CodeRef> codes, LocalDateTime now) {
        Map<String, Integer> quantities = new HashMap<>();
        for (CodeRef code : codes) {
            String key = code.batchId() + ":" + code.sku().skuId();
            quantities.merge(key, 1, Integer::sum);
        }
        for (long batchId : List.of(ACTIVE_BATCH_ID, FINISHED_BATCH_ID)) {
            long activityId = batchId == ACTIVE_BATCH_ID ? ACTIVE_ACTIVITY_ID : FINISHED_ACTIVITY_ID;
            int index = 0;
            for (SkuRef sku : skus) {
                int quantity = quantities.getOrDefault(batchId + ":" + sku.skuId(), 0);
                if (quantity == 0) {
                    continue;
                }
                long id = 9904242201L + (batchId == ACTIVE_BATCH_ID ? 0 : 100) + index++;
                String snapshot = "{\"brand\":\"云步童鞋\",\"productCode\":\"" + sku.productCode()
                    + "\",\"productName\":\"" + sku.productName() + "\",\"colorName\":\"" + sku.colorName()
                    + "\",\"sizeName\":\"" + sku.sizeName() + "\",\"retailPrice\":" + sku.price() + "}";
                db.insert("qrcode_batch_item", id, DemoShowcaseDb.row(
                    "tenant_id", DemoShowcaseDb.TENANT_ID, "batch_id", batchId, "activity_id", activityId,
                    "product_id", sku.productId(), "sku_id", sku.skuId(), "barcode_snapshot", sku.barcode(),
                    "product_snapshot", snapshot, "quantity", quantity, "seq_len", 10,
                    "seq_start", 1, "seq_end", quantity, "create_time", now.minusDays(22)));
            }
        }
    }

    private void updatePrizeOccupancy(List<CodeRef> codes) {
        Map<Long, Integer> counts = new LinkedHashMap<>();
        long activeBudgetUsed = 0;
        long finishedBudgetUsed = 0;
        for (CodeRef code : codes) {
            if (!"CLAIMED".equals(code.lifecycle())) {
                continue;
            }
            long prizeId;
            int amount;
            if (code.activityId() == FINISHED_ACTIVITY_ID) {
                prizeId = FINISHED_PRIZE_ID;
                amount = 100 + Math.floorMod(code.index(), 201);
            } else if (code.index() == 100) {
                prizeId = HIGH_PRIZE_ID;
                amount = 19900;
            } else if (code.index() % 11 == 0) {
                prizeId = FALLBACK_PRIZE_ID;
                amount = 100;
            } else {
                prizeId = RANDOM_PRIZE_ID;
                amount = 100 + Math.floorMod(code.index(), 101);
            }
            counts.merge(prizeId, 1, Integer::sum);
            if (code.activityId() == ACTIVE_ACTIVITY_ID) {
                activeBudgetUsed += amount;
            } else {
                finishedBudgetUsed += amount;
            }
            db.update("update qrcode_unique_code set claim_amount = ? where id = ?", amount, code.codeId());
            code.setPrize(prizeId, amount);
        }
        counts.forEach((prizeId, count) ->
            db.update("update qrcode_prize set occupied_qty = ? where id = ?", count, prizeId));
        db.update("update qrcode_activity set budget_used_fen = ? where id = ?",
            activeBudgetUsed, ACTIVE_ACTIVITY_ID);
        db.update("update qrcode_activity set budget_used_fen = ? where id = ?",
            finishedBudgetUsed, FINISHED_ACTIVITY_ID);
    }

    private void ensurePrintTemplate(LocalDateTime now) {
        Long existing = db.queryLong("select id from qrcode_print_template where tenant_id = ? "
            + "and is_default = '1' order by id limit 1", DemoShowcaseDb.TENANT_ID);
        if (existing != null) {
            return;
        }
        String design = "{\"version\":1,\"elements\":["
            + "{\"id\":\"qr\",\"type\":\"qrcode\",\"x\":2,\"y\":3,\"w\":17,\"h\":17,\"fontSizePt\":7,"
            + "\"bold\":false,\"align\":\"left\",\"showLabel\":false,\"errorCorrectionLevel\":\"M\"},"
            + "{\"id\":\"productCode\",\"type\":\"productCode\",\"x\":21,\"y\":3,\"w\":17,\"h\":4,"
            + "\"fontSizePt\":7,\"bold\":true,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"productName\",\"type\":\"productName\",\"x\":21,\"y\":7,\"w\":17,\"h\":3.4,"
            + "\"fontSizePt\":6.5,\"bold\":false,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"colorName\",\"type\":\"colorName\",\"x\":21,\"y\":10.6,\"w\":17,\"h\":3.4,"
            + "\"fontSizePt\":6.5,\"bold\":false,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"sizeName\",\"type\":\"sizeName\",\"x\":21,\"y\":14.2,\"w\":17,\"h\":3.4,"
            + "\"fontSizePt\":6.5,\"bold\":false,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"traceCode\",\"type\":\"traceCode\",\"x\":2,\"y\":21.5,\"w\":36,\"h\":4,"
            + "\"fontSizePt\":6,\"bold\":true,\"align\":\"left\",\"showLabel\":false},"
            + "{\"id\":\"footer\",\"type\":\"footer\",\"x\":2,\"y\":26,\"w\":36,\"h\":2.5,"
            + "\"fontSizePt\":5.5,\"bold\":false,\"align\":\"center\",\"showLabel\":false}"
            + "]}";
        db.insert("qrcode_print_template", 9904242601L, DemoShowcaseDb.row(
            "tenant_id", DemoShowcaseDb.TENANT_ID, "name", "40×30mm 吊牌预留区（演示）",
            "width_mm", new BigDecimal("40"), "height_mm", new BigDecimal("30"),
            "margin_mm", new BigDecimal("2"), "qr_size_mm", new BigDecimal("17"),
            "layout", "qr_left", "font_size_pt", new BigDecimal("7"),
            "show_fields", "[\"qrcode\",\"productCode\",\"productName\",\"colorName\",\"sizeName\",\"traceCode\"]",
            "design_json", design, "footer_text", "正品溯源，扫码核验", "is_default", "1",
            "create_by", 1, "create_time", now, "update_time", now));
    }

    public record SkuRef(long productId, String productCode, String productName, BigDecimal price,
                         long skuId, String colorName, String sizeName, String barcode) {
    }

    public static final class CodeRef {
        private final long codeId;
        private final String uniqueValue;
        private final SkuRef sku;
        private final long activityId;
        private final long batchId;
        private final String lifecycle;
        private final int dayOffset;
        private final int index;
        private long prizeId;
        private int amountFen;

        private CodeRef(long codeId, String uniqueValue, SkuRef sku, long activityId, long batchId,
                        String lifecycle, int dayOffset, int index) {
            this.codeId = codeId;
            this.uniqueValue = uniqueValue;
            this.sku = sku;
            this.activityId = activityId;
            this.batchId = batchId;
            this.lifecycle = lifecycle;
            this.dayOffset = dayOffset;
            this.index = index;
        }

        private void setPrize(long prizeId, int amountFen) {
            this.prizeId = prizeId;
            this.amountFen = amountFen;
        }

        public long codeId() { return codeId; }
        public String uniqueValue() { return uniqueValue; }
        public SkuRef sku() { return sku; }
        public long activityId() { return activityId; }
        public long batchId() { return batchId; }
        public String lifecycle() { return lifecycle; }
        public int dayOffset() { return dayOffset; }
        public int index() { return index; }
        public long prizeId() { return prizeId; }
        public int amountFen() { return amountFen; }
    }

    public record CatalogContext(List<SkuRef> skus, List<CodeRef> codes) {
    }
}

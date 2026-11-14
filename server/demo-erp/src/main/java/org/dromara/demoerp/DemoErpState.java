package org.dromara.demoerp;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Demo ERP 运行态：凭证库 / 内置商品库 / 已接收单据 / 故障注入开关
 */
@Component
public class DemoErpState {

    /** 合法凭证（appKey -> appSecret），可用配置 demo-erp.credentials 覆盖 */
    private final Map<String, String> credentials = new ConcurrentHashMap<>();

    /** 内置商品库（条码 -> 商品资料） */
    private final Map<String, Map<String, Object>> products = new ConcurrentHashMap<>();

    /** 已接收销售单 / 退货单（联调核查用） */
    private final List<Map<String, String>> saleOrders = new CopyOnWriteArrayList<>();
    private final List<Map<String, String>> returnOrders = new CopyOnWriteArrayList<>();

    /** 故障注入：剩余强制失败次数（sale/return/product） */
    private final Map<String, AtomicInteger> failCounters = new ConcurrentHashMap<>();

    public DemoErpState() {
        credentials.put("fawrs-demo", "demo-secret-dev-only");
        credentials.put("demo001", "demo001-secret");
        credentials.put("gjp-demo", "gjp-secret-dev-only");
        credentials.put("yonyou-demo", "yonyou-secret-dev-only");
        credentials.put("kingdee-demo", "kingdee-secret-dev-only");
        addProduct("ERP000000001", "ERP1001", "ERP-Demo运动鞋", "白色", "40", "259.00");
        addProduct("ERP000000002", "ERP1002", "ERP-Demo卫衣", "灰色", "L", "329.00");
        addProduct("ERP000000003", "ERP1003", "ERP-Demo休闲裤", "黑色", "32", "199.00");
    }

    private void addProduct(String barcode, String code, String name, String color, String size, String price) {
        products.put(barcode, Map.of(
            "barcode", barcode,
            "product_code", code,
            "product_name", name,
            "color_name", color,
            "size_name", size,
            "retail_price", new BigDecimal(price),
            "image_url", ""
        ));
    }

    public String secretOf(String appKey) {
        return credentials.get(appKey);
    }

    public void putCredential(String appKey, String appSecret) {
        credentials.put(appKey, appSecret);
    }

    public Map<String, Object> productOf(String barcode) {
        return products.get(barcode);
    }

    public Map<String, Map<String, Object>> products() {
        return products;
    }

    public List<Map<String, String>> saleOrders() {
        return saleOrders;
    }

    public List<Map<String, String>> returnOrders() {
        return returnOrders;
    }

    /** 设置某类型接口剩余强制失败次数（0=清除） */
    public void setFailCount(String type, int count) {
        failCounters.computeIfAbsent(type, k -> new AtomicInteger(0)).set(count);
    }

    /** 命中故障注入返回 true 并消耗一次 */
    public boolean consumeFail(String type) {
        AtomicInteger counter = failCounters.get(type);
        return counter != null && counter.get() > 0 && counter.decrementAndGet() >= 0;
    }

    public int failCountOf(String type) {
        AtomicInteger counter = failCounters.get(type);
        return counter == null ? 0 : counter.get();
    }

    /** 用友形态令牌仓库（token -> 过期时刻 ms）与签发计数 */
    private final Map<String, Long> yonyouTokens = new ConcurrentHashMap<>();
    private final AtomicInteger yonyouTokenIssues = new AtomicInteger(0);

    /** 金蝶形态会话仓库（sessionId -> 过期时刻 ms）与登录计数 */
    private final Map<String, Long> kingdeeSessions = new ConcurrentHashMap<>();
    private final AtomicInteger kingdeeLogins = new AtomicInteger(0);

    public String issueYonyouToken(long ttlSeconds) {
        String token = "YY-" + java.util.UUID.randomUUID().toString().replace("-", "");
        yonyouTokens.put(token, System.currentTimeMillis() + ttlSeconds * 1000);
        yonyouTokenIssues.incrementAndGet();
        return token;
    }

    public boolean validYonyouToken(String token) {
        Long expireAt = token == null ? null : yonyouTokens.get(token);
        return expireAt != null && expireAt > System.currentTimeMillis();
    }

    public int yonyouTokenIssues() {
        return yonyouTokenIssues.get();
    }

    public String issueKingdeeSession(long ttlSeconds) {
        String sessionId = "KD-" + java.util.UUID.randomUUID().toString().replace("-", "");
        kingdeeSessions.put(sessionId, System.currentTimeMillis() + ttlSeconds * 1000);
        kingdeeLogins.incrementAndGet();
        return sessionId;
    }

    public boolean validKingdeeSession(String sessionId) {
        Long expireAt = sessionId == null ? null : kingdeeSessions.get(sessionId);
        return expireAt != null && expireAt > System.currentTimeMillis();
    }

    public int kingdeeLogins() {
        return kingdeeLogins.get();
    }

    /** 吊销某形态全部令牌/会话（演练客户端自动重取） */
    public void revokeAuth(String type) {
        if ("yonyou".equals(type)) {
            yonyouTokens.clear();
        } else if ("kingdee".equals(type)) {
            kingdeeSessions.clear();
        }
    }

    public void reset() {
        saleOrders.clear();
        returnOrders.clear();
        failCounters.clear();
        yonyouTokens.clear();
        kingdeeSessions.clear();
        yonyouTokenIssues.set(0);
        kingdeeLogins.set(0);
    }
}

package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 活码扫码分流（门店端报销售，PRD §18.6）：
 * 普通商品条码 → 直接商品解析；活码 URL（含 c/s 参数）→ 验签 + 状态检查 + scan_log 留痕 → 按码的条码解析商品。
 * 未上报前重复扫码允许（只记录）；已上报/已领奖/非法码异常文案 + 记录。
 */
@Service
@RequiredArgsConstructor
public class QrcodeScanService {

    /** 文案：sign 非法/码不存在（PRD §18.11） */
    public static final String MSG_INVALID = "无法验证的二维码，谨防假冒";
    /** 文案：已领奖码再报销售 */
    public static final String MSG_CLAIMED = "该码已完成领奖，谨防假冒/重复使用";

    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final QrcodeScanLogMapper scanLogMapper;
    private final QrcodeSignService signService;
    private final ProductService productService;

    /**
     * 扫码解析分流：content 为活码 URL（含 c/s 参数）走活码链路，否则按普通条码解析商品。
     * 返回商品快照（含 qrcode.uniqueValue 时为活码命中）。
     */
    public Map<String, Object> scan(StoreLoginUser user, String content, String ip, String userAgent) {
        String raw = StringUtils.trim(content);
        if (StringUtils.isBlank(raw)) {
            throw new ServiceException("扫码内容不能为空");
        }
        String uniqueValue = param(raw, "c");
        String sign = param(raw, "s");
        if (uniqueValue == null && sign == null) {
            // 普通商品条码：直接解析（与 /resolve 一致）
            return productSnapshot(raw, null);
        }
        if (uniqueValue == null || sign == null) {
            record(user, null, uniqueValue, raw, QrcodeScanLog.RESULT_ABNORMAL, "活码参数不全", ip, userAgent);
            throw new ServiceException(MSG_INVALID);
        }

        QrcodeUniqueCode code = uniqueCodeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue));
        // 码不存在（含跨租户）与签名非法统一文案，不泄露码存在性
        if (code == null || !signService.verify(user.getTenantId(), uniqueValue, code.getActivityId(), sign)) {
            record(user, code, uniqueValue, raw, QrcodeScanLog.RESULT_ABNORMAL, "签名非法或码不存在", ip, userAgent);
            throw new ServiceException(MSG_INVALID);
        }
        if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
            record(user, code, uniqueValue, raw, QrcodeScanLog.RESULT_ABNORMAL, "已领奖码再报销售", ip, userAgent);
            throw new ServiceException(MSG_CLAIMED);
        }
        if (QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            record(user, code, uniqueValue, raw, QrcodeScanLog.RESULT_ABNORMAL, "重复报销售", ip, userAgent);
            throw new ServiceException("该码已上报过销售（单号" + code.getReportOrderNo() + "），请勿重复报单");
        }
        // 未上报：正常（上报前可重复扫码，只记录）
        record(user, code, uniqueValue, raw, QrcodeScanLog.RESULT_NORMAL, null, ip, userAgent);
        return productSnapshot(code.getSkuId() != null ? null : code.getBarcode(), code);
    }

    /**
     * 商品快照（扫码页即扫即显）；活码命中时带 qrcode 节点
     */
    private Map<String, Object> productSnapshot(String barcode, QrcodeUniqueCode code) {
        Map<String, Object> hit = code != null && code.getSkuId() != null
            ? productService.findBySkuId(code.getSkuId())
            : productService.findByBarcode(barcode);
        if (hit == null) {
            throw new ServiceException(code != null && code.getSkuId() != null
                ? "溯源码关联商品未建档或已停用" : "条码未建档：" + barcode);
        }
        Product product = (Product) hit.get("product");
        ProductSku sku = (ProductSku) hit.get("sku");
        Map<String, Object> data = new HashMap<>();
        data.put("barcode", hit.get("barcode"));
        data.put("productCode", product.getCode());
        data.put("productName", product.getName());
        data.put("colorName", sku.getColorName());
        data.put("sizeName", sku.getSizeName());
        data.put("skuId", sku.getId());
        data.put("sku", sku);
        data.put("retailPrice", product.getRetailPrice());
        if (code != null) {
            Map<String, Object> qrcode = new HashMap<>();
            qrcode.put("traceCode", code.getUniqueValue());
            qrcode.put("uniqueValue", code.getUniqueValue());
            qrcode.put("skuId", code.getSkuId());
            qrcode.put("activityId", code.getActivityId());
            data.put("qrcode", qrcode);
        }
        return data;
    }

    private void record(StoreLoginUser user, QrcodeUniqueCode code, String uniqueValue, String raw,
                        String result, String reason, String ip, String userAgent) {
        QrcodeScanLog log = new QrcodeScanLog();
        log.setTenantId(user.getTenantId());
        log.setCodeId(code == null ? null : code.getId());
        log.setCycleId(code == null ? null : code.getCurrentCycleId());
        log.setUniqueValue(uniqueValue);
        log.setRawValue(StringUtils.substring(raw, 0, 500));
        log.setScene(QrcodeScanLog.SCENE_STORE_REPORT);
        log.setResult(result);
        log.setReason(reason);
        log.setScannerType(scannerType(user));
        log.setScannerId(scannerId(user));
        log.setIp(StringUtils.substring(ip, 0, 64));
        log.setUserAgent(StringUtils.substring(userAgent, 0, 500));
        log.setCreateTime(LocalDateTime.now());
        scanLogMapper.insert(log);
    }

    private String scannerType(StoreLoginUser user) {
        return StoreIdentities.STAFF.equals(user.getIdentity()) ? "staff" : user.getIdentity();
    }

    private String scannerId(StoreLoginUser user) {
        if (StoreIdentities.STAFF.equals(user.getIdentity())) {
            return String.valueOf(user.getSalespersonId());
        }
        return user.getIdentity() + ":" + (user.getStoreId() == null ? user.getMerchantId() : user.getStoreId());
    }

    /**
     * 从扫码串解析 query 参数（活码 URL：...?c={唯一值}&s={sign}；兼容裸 "c=..&s=.." 串）
     */
    static String param(String raw, String name) {
        int q = raw.indexOf('?');
        String query = q >= 0 ? raw.substring(q + 1) : (raw.contains(name + "=") ? raw : null);
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && name.equals(pair.substring(0, eq))) {
                String value = pair.substring(eq + 1).trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }
}

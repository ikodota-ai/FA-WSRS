package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.service.QrcodeScanService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.dromara.fawrs.sales.dto.WarehouseShipBody;
import org.dromara.fawrs.sales.dto.SaleSubmitBody;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class WarehouseShipService {

    private static final int MAX_CONTENTS = 1000;

    private final WarehouseAccessService warehouseAccess;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeScanLogMapper scanLogMapper;
    private final QrcodeSignService signService;
    private final SaleService saleService;
    private final ProductService productService;
    private final WarehouseCodeInputParser parser;

    public Map<String, Object> scan(StoreLoginUser user, Long warehouseId, String content,
                                    String ip, String userAgent) {
        warehouseAccess.requireWarehouse(user, warehouseId);
        WarehouseCodeInputParser.Parsed parsed = null;
        QrcodeUniqueCode code = null;
        try {
            parsed = parser.parse(content);
            code = requireValidCode(user, parsed);
            Map<String, Object> result = productSnapshot(code);
            record(user, code, parsed, QrcodeScanLog.RESULT_NORMAL, null, ip, userAgent);
            return result;
        } catch (ServiceException exception) {
            record(user, code, parsed, QrcodeScanLog.RESULT_ABNORMAL,
                exception.getMessage(), ip, userAgent);
            throw exception;
        }
    }

    public Map<String, Object> ship(StoreLoginUser user, WarehouseShipBody body) {
        warehouseAccess.requireWarehouse(user, body.getWarehouseId());
        if (StringUtils.isBlank(body.getRequestId())) {
            throw new ServiceException("requestId 不能为空");
        }
        List<String> contents = body.getContents();
        if (contents == null || contents.isEmpty()) {
            throw new ServiceException("请至少扫描一枚溯源码");
        }
        if (contents.size() > MAX_CONTENTS) {
            throw new ServiceException("单批最多提交 " + MAX_CONTENTS + " 枚溯源码");
        }

        Map<String, SaleSubmitBody.ItemInput> grouped = new LinkedHashMap<>();
        Set<String> submittedValues = new HashSet<>();
        for (String content : contents) {
            WarehouseCodeInputParser.Parsed parsed = parser.parse(content);
            if (!submittedValues.add(parsed.uniqueValue())) {
                throw new ServiceException("本批存在重复溯源码：" + parsed.uniqueValue());
            }
            QrcodeUniqueCode code = requireValidCode(user, parsed);
            String key = code.getSkuId() != null ? "SKU:" + code.getSkuId()
                : "BC:" + StringUtils.trim(code.getBarcode());
            SaleSubmitBody.ItemInput item = grouped.computeIfAbsent(key, ignored -> {
                SaleSubmitBody.ItemInput created = new SaleSubmitBody.ItemInput();
                created.setSkuId(code.getSkuId());
                created.setBarcode(code.getBarcode());
                created.setQty(0);
                created.setTraceCodes(new ArrayList<>());
                return created;
            });
            item.setQty(item.getQty() + 1);
            item.getTraceCodes().add(code.getUniqueValue());
        }

        SaleSubmitBody submit = new SaleSubmitBody();
        submit.setRequestId(body.getRequestId());
        submit.setStoreId(body.getWarehouseId());
        submit.setSource("scan");
        submit.setItems(new ArrayList<>(grouped.values()));
        submit.setSalespersonIds(null);
        submit.setClaimSalespersonId(null);
        return saleService.submit(user, submit, SaleSubmitOptions.warehouse());
    }

    private QrcodeUniqueCode requireValidCode(StoreLoginUser user,
                                              WarehouseCodeInputParser.Parsed parsed) {
        QrcodeUniqueCode code = codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getTenantId, user.getTenantId())
            .eq(QrcodeUniqueCode::getUniqueValue, parsed.uniqueValue()));
        if (code == null || (parsed.sign() != null
            && !signService.verify(user.getTenantId(), parsed.uniqueValue(),
                code.getActivityId(), parsed.sign()))) {
            throw new ServiceException(QrcodeScanService.MSG_INVALID);
        }
        if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
            throw new ServiceException(QrcodeScanService.MSG_CLAIMED);
        }
        if (QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            throw new ServiceException("该码已上报过销售（单号" + code.getReportOrderNo() + "），请勿重复报单");
        }
        return code;
    }

    private Map<String, Object> productSnapshot(QrcodeUniqueCode code) {
        Map<String, Object> hit = code.getSkuId() != null
            ? productService.findBySkuId(code.getSkuId())
            : productService.findByBarcode(code.getBarcode());
        if (hit == null) {
            throw new ServiceException(code.getSkuId() != null
                ? "溯源码关联商品未建档或已停用" : "条码未建档：" + code.getBarcode());
        }
        Product product = (Product) hit.get("product");
        ProductSku sku = (ProductSku) hit.get("sku");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("barcode", hit.get("barcode"));
        result.put("productCode", product.getCode());
        result.put("productName", product.getName());
        result.put("colorName", sku.getColorName());
        result.put("sizeName", sku.getSizeName());
        result.put("skuId", sku.getId());
        result.put("retailPrice", product.getRetailPrice());
        Map<String, Object> qrcode = new LinkedHashMap<>();
        qrcode.put("traceCode", code.getUniqueValue());
        qrcode.put("uniqueValue", code.getUniqueValue());
        qrcode.put("skuId", code.getSkuId());
        qrcode.put("activityId", code.getActivityId());
        result.put("qrcode", qrcode);
        return result;
    }

    private void record(StoreLoginUser user, QrcodeUniqueCode code,
                        WarehouseCodeInputParser.Parsed parsed, String result,
                        String reason, String ip, String userAgent) {
        QrcodeScanLog log = new QrcodeScanLog();
        log.setTenantId(user.getTenantId());
        log.setCodeId(code == null ? null : code.getId());
        log.setCycleId(code == null ? null : code.getCurrentCycleId());
        log.setUniqueValue(parsed == null ? null : parsed.uniqueValue());
        log.setRawValue(StringUtils.substring(parsed == null ? null : parsed.raw(), 0, 500));
        log.setScene(QrcodeScanLog.SCENE_WAREHOUSE_SHIP);
        log.setResult(result);
        log.setReason(reason);
        log.setScannerType(user.getIdentity());
        log.setScannerId(String.valueOf(user.getUserId()));
        log.setIp(StringUtils.substring(ip, 0, 64));
        log.setUserAgent(StringUtils.substring(userAgent, 0, 500));
        log.setCreateTime(LocalDateTime.now());
        scanLogMapper.insert(log);
    }
}

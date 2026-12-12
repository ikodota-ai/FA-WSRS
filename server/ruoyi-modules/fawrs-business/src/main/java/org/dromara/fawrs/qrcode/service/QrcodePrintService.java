package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.domain.ProductSku;
import org.dromara.fawrs.masterdata.domain.SkuBarcode;
import org.dromara.fawrs.masterdata.mapper.SkuBarcodeMapper;
import org.dromara.fawrs.masterdata.service.ProductService;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.domain.QrcodeBatchItem;
import org.dromara.fawrs.qrcode.domain.QrcodePrintTemplate;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.dto.QrcodeLabelDesign;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchItemMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeBatchMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePrintTemplateMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class QrcodePrintService {

    private static final int MAX_LABELS = 2000;
    private static final int QR_PIXEL_SIZE = 240;
    private static final Set<String> SUPPORTED_FIELDS = Set.of(
        "brand", "productCode", "productName", "colorName", "sizeName", "retailPrice", "barcode",
        "traceCode", "itemCode");
    private static final List<String> DEFAULT_FIELDS = List.of(
        "productCode", "productName", "colorName", "sizeName", "traceCode");
    public static final Map<String, String> FIELD_LABELS = Map.of(
        "brand", "品牌",
        "productCode", "货号",
        "productName", "品名",
        "colorName", "颜色",
        "sizeName", "尺码",
        "retailPrice", "吊牌价",
        "barcode", "条码",
        "traceCode", "溯源码",
        "itemCode", "单件码",
        "itemBarcode", "单件码条码");

    private final QrcodePrintTemplateMapper templateMapper;
    private final QrcodeBatchMapper batchMapper;
    private final QrcodeBatchItemMapper batchItemMapper;
    private final QrcodeUniqueCodeMapper uniqueCodeMapper;
    private final ProductService productService;
    private final SkuBarcodeMapper skuBarcodeMapper;
    private final QrcodeSignService signService;

    public List<QrcodePrintTemplate> listTemplates() {
        return templateMapper.selectList(new LambdaQueryWrapper<QrcodePrintTemplate>()
            .orderByDesc(QrcodePrintTemplate::getIsDefault)
            .orderByDesc(QrcodePrintTemplate::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createTemplate(QrcodePrintTemplate template) {
        String tenantId = currentTenantId();
        normalizeAndValidate(template);
        template.setId(null);
        template.setTenantId(tenantId);
        template.setCreateBy(LoginHelper.getUserId());
        template.setCreateTime(LocalDateTime.now());
        template.setUpdateBy(null);
        template.setUpdateTime(null);
        if ("1".equals(template.getIsDefault())) {
            clearDefault(tenantId, null);
        }
        templateMapper.insert(template);
        return template.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateTemplate(Long id, QrcodePrintTemplate body) {
        QrcodePrintTemplate existing = requireTemplate(id);
        normalizeAndValidate(body);
        body.setId(existing.getId());
        body.setTenantId(existing.getTenantId());
        body.setCreateBy(existing.getCreateBy());
        body.setCreateTime(existing.getCreateTime());
        body.setUpdateBy(LoginHelper.getUserId());
        body.setUpdateTime(LocalDateTime.now());
        if ("1".equals(body.getIsDefault())) {
            clearDefault(existing.getTenantId(), existing.getId());
        }
        templateMapper.updateById(body);
    }

    public void deleteTemplate(Long id) {
        requireTemplate(id);
        templateMapper.deleteById(id);
    }

    public QrcodePrintTemplate requireTemplate(Long id) {
        QrcodePrintTemplate template = templateMapper.selectById(id);
        if (template == null || !currentTenantId().equals(template.getTenantId())) {
            throw new ServiceException("打印模板不存在", 404);
        }
        return template;
    }

    public String renderHtml(Long batchId, Long templateId, Long skuId, Long seqStart, Long seqEnd) {
        QrcodePrintTemplate template = resolveTemplate(templateId);
        List<LabelData> labels = loadLabels(batchId, skuId, seqStart, seqEnd, template);
        return buildHtml(template, labels);
    }

    public QrcodePrintTemplate resolveTemplate(Long templateId) {
        QrcodePrintTemplate template = templateId == null ? defaultTemplate() : requireTemplate(templateId);
        normalizeAndValidate(template);
        return template;
    }

    public List<LabelData> loadLabels(Long batchId, Long skuId, Long seqStart, Long seqEnd,
                                      QrcodePrintTemplate template) {
        QrcodeBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            throw new ServiceException("批次不存在", 404);
        }
        validateTemplateForBatch(template, batch);
        validateSequenceRange(seqStart, seqEnd);

        List<QrcodeBatchItem> batchItemList = batchItemMapper.selectList(new LambdaQueryWrapper<QrcodeBatchItem>()
            .eq(QrcodeBatchItem::getBatchId, batchId));
        Map<Long, QrcodeBatchItem> batchItems = new LinkedHashMap<>();
        for (QrcodeBatchItem item : batchItemList) {
            batchItems.put(item.getId(), item);
        }

        List<String> skuBarcodes = List.of();
        List<Long> skuBatchItemIds = List.of();
        if (skuId != null) {
            skuBarcodes = skuBarcodeMapper.selectList(new LambdaQueryWrapper<SkuBarcode>()
                    .eq(SkuBarcode::getSkuId, skuId))
                .stream()
                .map(SkuBarcode::getBarcode)
                .filter(StringUtils::isNotBlank)
                .map(String::trim)
                .distinct()
                .toList();
            skuBatchItemIds = batchItemList.stream()
                .filter(item -> skuId.equals(item.getSkuId()))
                .map(QrcodeBatchItem::getId)
                .toList();
        }

        boolean itemOnly = !traceEnabled(batch) && itemEnabled(batch);
        LambdaQueryWrapper<QrcodeUniqueCode> codeQuery = new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getBatchId, batchId);
        if (skuId != null) {
            List<String> filterBarcodes = skuBarcodes;
            List<Long> filterItemIds = skuBatchItemIds;
            codeQuery.and(wrapper -> {
                wrapper.eq(QrcodeUniqueCode::getSkuId, skuId);
                if (!filterBarcodes.isEmpty()) {
                    wrapper.or().in(QrcodeUniqueCode::getBarcode, filterBarcodes);
                }
                if (!filterItemIds.isEmpty()) {
                    wrapper.or().in(QrcodeUniqueCode::getBatchItemId, filterItemIds);
                }
            });
        }
        codeQuery
            .ge(seqStart != null && itemOnly, QrcodeUniqueCode::getItemSeqNum, seqStart)
            .le(seqEnd != null && itemOnly, QrcodeUniqueCode::getItemSeqNum, seqEnd)
            .ge(seqStart != null && !itemOnly, QrcodeUniqueCode::getSeqNum, seqStart)
            .le(seqEnd != null && !itemOnly, QrcodeUniqueCode::getSeqNum, seqEnd)
            .orderByAsc(itemOnly, QrcodeUniqueCode::getBarcode)
            .orderByAsc(itemOnly, QrcodeUniqueCode::getItemSeqNum)
            .orderByAsc(!itemOnly, QrcodeUniqueCode::getSeqNum);
        List<QrcodeUniqueCode> codes = uniqueCodeMapper.selectList(codeQuery);
        if (codes.isEmpty()) {
            throw new ServiceException("打印范围内没有可打印的码");
        }
        if (codes.size() > MAX_LABELS) {
            throw new ServiceException("单次最多打印 2000 枚，请缩小序号范围");
        }

        List<LabelData> labels = new ArrayList<>();
        List<String> missingSnapshotCodes = new ArrayList<>();
        Map<String, Map<String, String>> productLookupCache = new HashMap<>();
        for (QrcodeUniqueCode code : codes) {
            QrcodeBatchItem item = resolveBatchItem(code, batchItems, batchItemList);
            Map<String, String> fields = snapshotFields(code, item, productLookupCache);
            if (fields == null) {
                missingSnapshotCodes.add(code.getUniqueValue());
                continue;
            }
            labels.add(new LabelData(code, fields));
        }
        if (!missingSnapshotCodes.isEmpty()) {
            String preview = String.join("、", missingSnapshotCodes.stream().limit(10).toList());
            throw new ServiceException("以下历史溯源码缺少商品快照，无法打印：" + preview
                + (missingSnapshotCodes.size() > 10 ? " 等" : ""));
        }
        return labels;
    }

    private void validateSequenceRange(Long seqStart, Long seqEnd) {
        if (seqStart != null && seqStart < 1 || seqEnd != null && seqEnd < 1) {
            throw new ServiceException("序号范围不正确");
        }
        if (seqStart != null && seqEnd != null) {
            if (seqEnd < seqStart) {
                throw new ServiceException("结束序号不能小于开始序号");
            }
            if (seqEnd - seqStart + 1 > MAX_LABELS) {
                throw new ServiceException("单次最多打印 2000 枚，请缩小序号范围");
            }
        }
    }

    private QrcodeBatchItem resolveBatchItem(QrcodeUniqueCode code, Map<Long, QrcodeBatchItem> batchItems,
                                             List<QrcodeBatchItem> batchItemList) {
        QrcodeBatchItem direct = code.getBatchItemId() == null ? null : batchItems.get(code.getBatchItemId());
        if (direct != null && StringUtils.isNotBlank(direct.getProductSnapshot())) {
            return direct;
        }
        if (StringUtils.isNotBlank(code.getBarcode())) {
            QrcodeBatchItem barcodeMatch = batchItemList.stream()
                .filter(item -> code.getBarcode().equals(item.getBarcodeSnapshot()))
                .filter(item -> StringUtils.isNotBlank(item.getProductSnapshot()))
                .findFirst()
                .orElse(null);
            if (barcodeMatch != null) {
                return barcodeMatch;
            }
        }
        if (code.getSkuId() != null) {
            QrcodeBatchItem skuMatch = batchItemList.stream()
                .filter(item -> code.getSkuId().equals(item.getSkuId()))
                .filter(item -> StringUtils.isNotBlank(item.getProductSnapshot()))
                .findFirst()
                .orElse(null);
            if (skuMatch != null) {
                return skuMatch;
            }
        }
        return direct;
    }

    private Map<String, String> snapshotFields(QrcodeUniqueCode code, QrcodeBatchItem item,
                                               Map<String, Map<String, String>> productLookupCache) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (item != null && StringUtils.isNotBlank(item.getProductSnapshot())) {
            try {
                Map<String, Object> snapshot = JSONUtil.parseObj(item.getProductSnapshot());
                snapshot.forEach((key, value) -> fields.put(key, value == null ? "" : String.valueOf(value)));
            } catch (Exception ignored) {
                fields.clear();
            }
        }
        if (fields.isEmpty()) {
            Map<String, String> currentProduct = null;
            if (code.getSkuId() != null) {
                currentProduct = productFieldsBySku(code.getSkuId(), productLookupCache);
            }
            if (currentProduct == null && item != null && item.getSkuId() != null) {
                currentProduct = productFieldsBySku(item.getSkuId(), productLookupCache);
            }
            if (currentProduct == null && StringUtils.isNotBlank(code.getBarcode())) {
                currentProduct = productFieldsByBarcode(code.getBarcode(), productLookupCache);
            }
            if (currentProduct == null && item != null && StringUtils.isNotBlank(item.getBarcodeSnapshot())) {
                currentProduct = productFieldsByBarcode(item.getBarcodeSnapshot(), productLookupCache);
            }
            if (currentProduct != null) {
                fields.putAll(currentProduct);
            }
        }
        if (fields.isEmpty()) {
            return null;
        }
        fields.put("traceCode", code.getUniqueValue());
        fields.put("itemCode", code.getItemCode());
        if (StringUtils.isBlank(fields.get("barcode"))) {
            fields.put("barcode", code.getBarcode());
        }
        if (StringUtils.isBlank(fields.get("barcode")) && item != null) {
            fields.put("barcode", item.getBarcodeSnapshot());
        }
        return fields;
    }

    private Map<String, String> productFieldsBySku(Long skuId,
                                                    Map<String, Map<String, String>> cache) {
        String cacheKey = "sku:" + skuId;
        if (cache.containsKey(cacheKey)) {
            return cache.get(cacheKey);
        }
        Map<String, String> fields = productFields(productService.findBySkuId(skuId));
        cache.put(cacheKey, fields);
        return fields;
    }

    private Map<String, String> productFieldsByBarcode(String barcode,
                                                        Map<String, Map<String, String>> cache) {
        String normalizedBarcode = barcode.trim();
        String cacheKey = "barcode:" + normalizedBarcode;
        if (cache.containsKey(cacheKey)) {
            return cache.get(cacheKey);
        }
        Map<String, String> fields = productFields(productService.findByBarcode(normalizedBarcode));
        cache.put(cacheKey, fields);
        return fields;
    }

    private Map<String, String> productFields(Map<String, Object> hit) {
        if (hit == null) {
            return null;
        }
        Product product = (Product) hit.get("product");
        ProductSku sku = (ProductSku) hit.get("sku");
        if (product == null || sku == null) {
            return null;
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("brand", product.getBrand());
        fields.put("productCode", product.getCode());
        fields.put("productName", product.getName());
        fields.put("colorName", sku.getColorName());
        fields.put("sizeName", sku.getSizeName());
        fields.put("retailPrice", product.getRetailPrice() == null ? "" : product.getRetailPrice().toPlainString());
        fields.put("barcode", hit.get("barcode") == null ? null : String.valueOf(hit.get("barcode")));
        return fields;
    }

    private void validateTemplateForBatch(QrcodePrintTemplate template, QrcodeBatch batch) {
        if (template == null) {
            return;
        }
        QrcodeLabelDesign design = QrcodeLabelDesign.parse(template.getDesignJson(),
            template.getWidthMm(), template.getHeightMm());
        Set<String> types = new java.util.HashSet<>();
        if (design == null) {
            types.add(QrcodeLabelDesign.TYPE_QRCODE);
            types.addAll(parseFields(template.getShowFields()));
        } else {
            design.getElements().forEach(element -> types.add(element.getType()));
        }
        boolean traceEnabled = traceEnabled(batch);
        boolean itemEnabled = itemEnabled(batch);
        if (types.contains(QrcodeLabelDesign.TYPE_QRCODE) && !traceEnabled) {
            throw new ServiceException("该批次未生成溯源码，不能使用含溯源二维码的模板");
        }
        if (types.contains("traceCode") && !traceEnabled) {
            throw new ServiceException("该批次未生成溯源码，不能使用含溯源码文字的模板");
        }
        if ((types.contains("itemCode") || types.contains(QrcodeLabelDesign.TYPE_ITEM_BARCODE))
            && !itemEnabled) {
            throw new ServiceException("该批次未生成单件码，请更换不含单件码元素的模板");
        }
    }

    private boolean traceEnabled(QrcodeBatch batch) {
        return !"0".equals(batch.getTraceEnabled());
    }

    private boolean itemEnabled(QrcodeBatch batch) {
        return "1".equals(batch.getItemEnabled());
    }

    private String buildHtml(QrcodePrintTemplate template, List<LabelData> labels) {
        QrcodeLabelDesign design = QrcodeLabelDesign.parse(template.getDesignJson(),
            template.getWidthMm(), template.getHeightMm());
        if (design != null) {
            return buildDesignHtml(template, design, labels);
        }
        List<String> showFields = parseFields(template.getShowFields());
        StringBuilder html = new StringBuilder(64 * 1024);
        html.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">")
            .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            .append("<title>溯源标签打印</title><style>")
            .append("@page { size: ").append(cssNumber(template.getWidthMm())).append("mm ")
            .append(cssNumber(template.getHeightMm())).append("mm; margin: 0; }")
            .append("html, body { margin: 0; padding: 0; }")
            .append("body { font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Microsoft YaHei', sans-serif; }")
            .append(".label { box-sizing: border-box; width: ").append(cssNumber(template.getWidthMm()))
            .append("mm; height: ").append(cssNumber(template.getHeightMm()))
            .append("mm; padding: ").append(cssNumber(template.getMarginMm()))
            .append("mm; overflow: hidden; page-break-after: always; break-after: page; ")
            .append("display: flex; color: #1f2329; }")
            .append(".label:last-child { page-break-after: auto; break-after: auto; }")
            .append("body.layout-qr_left .label { flex-direction: row; align-items: center; }")
            .append("body.layout-qr_top .label { flex-direction: column; align-items: center; }")
            .append(".qr { width: ").append(cssNumber(template.getQrSizeMm()))
            .append("mm; height: ").append(cssNumber(template.getQrSizeMm()))
            .append("mm; flex: 0 0 ").append(cssNumber(template.getQrSizeMm())).append("mm; }")
            .append(".info { min-width: 0; flex: 1; line-height: 1.25; font-size: ")
            .append(cssNumber(template.getFontSizePt())).append("pt; }")
            .append("body.layout-qr_left .info { margin-left: 1.5mm; }")
            .append("body.layout-qr_top .info { width: 100%; margin-top: 1mm; }")
            .append(".field { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }")
            .append(".trace { font-family: monospace; font-weight: 700; }")
            .append(".footer { margin-top: 0.6mm; color: #606266; }")
            .append("</style></head><body class=\"layout-").append(escape(template.getLayout())).append("\">");
        QRCodeWriter writer = new QRCodeWriter();
        for (LabelData label : labels) {
            html.append("<div class=\"label\"><img class=\"qr\" alt=\"溯源码\" src=\"data:image/png;base64,")
                .append(qrBase64(writer, label.code()))
                .append("\"><div class=\"info\">");
            for (String field : showFields) {
                String value = label.fields().get(field);
                if (StringUtils.isBlank(value)) {
                    continue;
                }
                html.append("<div class=\"field").append("traceCode".equals(field) ? " trace" : "").append("\">")
                    .append(escape(FIELD_LABELS.getOrDefault(field, field))).append("：")
                    .append(escape(value)).append("</div>");
            }
            if (StringUtils.isNotBlank(template.getFooterText())) {
                html.append("<div class=\"footer\">").append(escape(template.getFooterText())).append("</div>");
            }
            html.append("</div></div>");
        }
        return html.append("</body></html>").toString();
    }

    private String buildDesignHtml(QrcodePrintTemplate template, QrcodeLabelDesign design, List<LabelData> labels) {
        StringBuilder html = new StringBuilder(64 * 1024);
        html.append("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">")
            .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
            .append("<title>溯源标签打印</title><style>")
            .append("@page { size: ").append(cssNumber(template.getWidthMm())).append("mm ")
            .append(cssNumber(template.getHeightMm())).append("mm; margin: 0; }")
            .append("html, body { margin: 0; padding: 0; }")
            .append("body { font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Microsoft YaHei', sans-serif; }")
            .append(".label { position: relative; box-sizing: border-box; overflow: hidden; ")
            .append("width: ").append(cssNumber(template.getWidthMm())).append("mm; height: ")
            .append(cssNumber(template.getHeightMm())).append("mm; padding: 0; color: #1f2329; ")
            .append("page-break-after: always; break-after: page; }")
            .append(".label:last-child { page-break-after: auto; break-after: auto; }")
            .append(".element { position: absolute; box-sizing: border-box; overflow: hidden; ")
            .append("white-space: nowrap; text-overflow: ellipsis; }")
            .append(".text { line-height: 1.15; }")
            .append(".trace { font-family: 'SFMono-Regular', Consolas, monospace; }")
            .append(".footer { color: #606266; }")
            .append("</style></head><body>");
        QRCodeWriter writer = new QRCodeWriter();
        for (LabelData label : labels) {
            html.append("<div class=\"label\">");
            for (QrcodeLabelDesign.Element element : design.getElements()) {
                String position = elementStyle(element);
                if ("qrcode".equals(element.getType())) {
                    html.append("<img class=\"element qr\" alt=\"溯源码\" style=\"").append(position)
                        .append("\" src=\"data:image/png;base64,")
                        .append(qrBase64(writer, label.code())).append("\">");
                    continue;
                }
                if (QrcodeLabelDesign.TYPE_ITEM_BARCODE.equals(element.getType())) {
                    html.append("<img class=\"element barcode\" alt=\"单件码条码\" style=\"").append(position)
                        .append("\" src=\"data:image/png;base64,")
                        .append(QrcodeBarcodeRenderer.pngBase64(label.code().getItemCode(), 600, 180))
                        .append("\">");
                    continue;
                }
                String value = fieldValue(template, label.fields(), element.getType());
                if (StringUtils.isBlank(value)) {
                    continue;
                }
                String text = Boolean.TRUE.equals(element.getShowLabel())
                    ? FIELD_LABELS.getOrDefault(element.getType(), element.getType()) + "：" + value : value;
                html.append("<div class=\"element text")
                    .append("traceCode".equals(element.getType()) ? " trace" : "")
                    .append("footer".equals(element.getType()) ? " footer" : "")
                    .append("\" style=\"").append(position)
                    .append("font-size:").append(cssNumber(element.getFontSizePt())).append("pt;")
                    .append("font-weight:").append(Boolean.TRUE.equals(element.getBold()) ? "700" : "400").append(';')
                    .append("text-align:").append(escape(element.getAlign())).append(';')
                    .append("line-height:").append(cssNumber(element.getH())).append("mm;\">")
                    .append(escape(text)).append("</div>");
            }
            html.append("</div>");
        }
        return html.append("</body></html>").toString();
    }

    private String elementStyle(QrcodeLabelDesign.Element element) {
        return "left:" + cssNumber(element.getX()) + "mm;"
            + "top:" + cssNumber(element.getY()) + "mm;"
            + "width:" + cssNumber(element.getW()) + "mm;"
            + "height:" + cssNumber(element.getH()) + "mm;";
    }

    public String fieldValue(QrcodePrintTemplate template, Map<String, String> fields, String type) {
        if ("footer".equals(type)) {
            return StringUtils.trimToEmpty(template.getFooterText());
        }
        return fields.getOrDefault(type, "");
    }

    private String qrBase64(QRCodeWriter writer, QrcodeUniqueCode code) {
        try {
            String content = signService.qrContent(code.getTenantId(), code.getUniqueValue(), code.getActivityId());
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, QR_PIXEL_SIZE, QR_PIXEL_SIZE);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            return Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (Exception exception) {
            throw new ServiceException("生成溯源二维码失败：" + code.getUniqueValue());
        }
    }

    private void normalizeAndValidate(QrcodePrintTemplate template) {
        if (template == null) {
            throw new ServiceException("模板内容不能为空");
        }
        if (StringUtils.isBlank(template.getName())) {
            throw new ServiceException("模板名称不能为空");
        }
        if (template.getName().trim().length() > 100) {
            throw new ServiceException("模板名称不能超过 100 个字符");
        }
        template.setName(template.getName().trim());
        BigDecimal minSize = new BigDecimal("15");
        BigDecimal maxSize = new BigDecimal("100");
        if (template.getWidthMm() == null || template.getHeightMm() == null
            || template.getWidthMm().compareTo(minSize) < 0 || template.getWidthMm().compareTo(maxSize) > 0
            || template.getHeightMm().compareTo(minSize) < 0 || template.getHeightMm().compareTo(maxSize) > 0) {
            throw new ServiceException("标签宽度和高度必须在 15~100mm 之间");
        }
        if (template.getMarginMm() == null) {
            template.setMarginMm(new BigDecimal("2"));
        }
        if (template.getMarginMm().compareTo(BigDecimal.ZERO) < 0
            || template.getMarginMm().compareTo(new BigDecimal("10")) > 0
            || template.getMarginMm().multiply(new BigDecimal("2"))
            .compareTo(template.getWidthMm().min(template.getHeightMm())) >= 0) {
            throw new ServiceException("页边距超出标签可打印区域");
        }
        if (template.getQrSizeMm() == null) {
            template.setQrSizeMm(new BigDecimal("18"));
        }
        BigDecimal availableWidth = template.getWidthMm().subtract(template.getMarginMm().multiply(new BigDecimal("2")));
        BigDecimal availableHeight = template.getHeightMm().subtract(template.getMarginMm().multiply(new BigDecimal("2")));
        if (template.getQrSizeMm().compareTo(new BigDecimal("5")) < 0
            || template.getQrSizeMm().compareTo(availableWidth) > 0
            || template.getQrSizeMm().compareTo(availableHeight) > 0) {
            throw new ServiceException("二维码尺寸超出标签可打印区域");
        }
        if (StringUtils.isBlank(template.getLayout())) {
            template.setLayout(QrcodePrintTemplate.LAYOUT_QR_LEFT);
        }
        if (!QrcodePrintTemplate.LAYOUT_QR_LEFT.equals(template.getLayout())
            && !QrcodePrintTemplate.LAYOUT_QR_TOP.equals(template.getLayout())) {
            throw new ServiceException("标签布局仅支持 qr_left 或 qr_top");
        }
        if (template.getFontSizePt() == null) {
            template.setFontSizePt(new BigDecimal("7"));
        }
        if (template.getFontSizePt().compareTo(new BigDecimal("4")) < 0
            || template.getFontSizePt().compareTo(new BigDecimal("20")) > 0) {
            throw new ServiceException("字号必须在 4~20pt 之间");
        }
        template.setShowFields(JSONUtil.toJsonStr(parseFields(template.getShowFields())));
        QrcodeLabelDesign design = QrcodeLabelDesign.parse(template.getDesignJson(),
            template.getWidthMm(), template.getHeightMm());
        if (design != null) {
            template.setDesignJson(design.toJson());
        }
        if (StringUtils.isBlank(template.getIsDefault())) {
            template.setIsDefault("0");
        }
        if (!"0".equals(template.getIsDefault()) && !"1".equals(template.getIsDefault())) {
            throw new ServiceException("默认标记不正确");
        }
        if (StringUtils.isNotBlank(template.getFooterText()) && template.getFooterText().length() > 200) {
            throw new ServiceException("底部文案不能超过 200 个字符");
        }
    }

    private List<String> parseFields(String raw) {
        if (StringUtils.isBlank(raw)) {
            return DEFAULT_FIELDS;
        }
        List<String> fields;
        try {
            String trimmed = raw.trim();
            if (trimmed.startsWith("[")) {
                fields = JSONUtil.parseArray(trimmed).stream().map(String::valueOf).toList();
            } else {
                fields = List.of(trimmed.split(","));
            }
        } catch (Exception exception) {
            throw new ServiceException("打印字段配置不是合法 JSON 数组");
        }
        fields = fields.stream().map(String::trim).filter(StringUtils::isNotBlank).distinct().toList();
        if (fields.isEmpty()) {
            return DEFAULT_FIELDS;
        }
        for (String field : fields) {
            if (!SUPPORTED_FIELDS.contains(field)) {
                throw new ServiceException("不支持的打印字段：" + field);
            }
        }
        return fields;
    }

    private QrcodePrintTemplate defaultTemplate() {
        QrcodePrintTemplate template = templateMapper.selectOne(new LambdaQueryWrapper<QrcodePrintTemplate>()
            .eq(QrcodePrintTemplate::getIsDefault, "1")
            .orderByDesc(QrcodePrintTemplate::getId)
            .last("limit 1"));
        if (template != null) {
            return template;
        }
        template = new QrcodePrintTemplate();
        template.setName("默认 40×30mm");
        template.setWidthMm(new BigDecimal("40"));
        template.setHeightMm(new BigDecimal("30"));
        template.setMarginMm(new BigDecimal("2"));
        template.setQrSizeMm(new BigDecimal("18"));
        template.setLayout(QrcodePrintTemplate.LAYOUT_QR_LEFT);
        template.setFontSizePt(new BigDecimal("7"));
        template.setShowFields(JSONUtil.toJsonStr(DEFAULT_FIELDS));
        template.setIsDefault("0");
        return template;
    }

    private void clearDefault(String tenantId, Long excludeId) {
        templateMapper.update(null, new LambdaUpdateWrapper<QrcodePrintTemplate>()
            .eq(QrcodePrintTemplate::getTenantId, tenantId)
            .ne(excludeId != null, QrcodePrintTemplate::getId, excludeId)
            .eq(QrcodePrintTemplate::getIsDefault, "1")
            .set(QrcodePrintTemplate::getIsDefault, "0"));
    }

    private String currentTenantId() {
        return TenantHelper.getTenantId();
    }

    private String escape(Object value) {
        if (value == null) {
            return "";
        }
        return String.valueOf(value)
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }

    private String cssNumber(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    public record LabelData(QrcodeUniqueCode code, Map<String, String> fields) {
    }
}

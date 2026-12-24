package org.dromara.fawrs.qrcode.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Data
public class QrcodeLabelDesign {

    public static final int VERSION = 1;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Set<String> FIELD_TYPES = Set.of(
        "brand", "productCode", "productName", "colorName", "sizeName",
        "retailPrice", "barcode", "traceCode", "itemCode", "footer");
    public static final String TYPE_QRCODE = "qrcode";
    public static final String TYPE_ITEM_BARCODE = "itemBarcode";

    private Integer version;
    private List<Element> elements;

    @Data
    public static class Element {
        private String id;
        private String type;
        private BigDecimal x;
        private BigDecimal y;
        private BigDecimal w;
        private BigDecimal h;
        private BigDecimal fontSizePt;
        private Boolean bold;
        private String align;
        private Boolean showLabel;
        private String errorCorrectionLevel;
    }

    public static QrcodeLabelDesign parse(String json, BigDecimal widthMm, BigDecimal heightMm) {
        if (StringUtils.isBlank(json)) {
            return null;
        }
        QrcodeLabelDesign design;
        try {
            design = OBJECT_MAPPER.readValue(json, QrcodeLabelDesign.class);
        } catch (Exception exception) {
            throw new ServiceException("标签设计 JSON 格式不正确");
        }
        if (design.version == null || design.version != VERSION) {
            throw new ServiceException("标签设计版本仅支持 1");
        }
        if (design.elements == null || design.elements.isEmpty()) {
            throw new ServiceException("标签设计至少需要一个二维码和文本元素");
        }

        Set<String> elementIds = new HashSet<>();
        int qrCount = 0;
        int itemBarcodeCount = 0;
        for (Element element : design.elements) {
            if (element == null) {
                throw new ServiceException("标签元素不能为空");
            }
            if (StringUtils.isBlank(element.getId()) || element.getId().length() > 64
                || !elementIds.add(element.getId())) {
                throw new ServiceException("标签元素 ID 不能为空且不能重复");
            }
            if (!TYPE_QRCODE.equals(element.getType())
                && !TYPE_ITEM_BARCODE.equals(element.getType())
                && !FIELD_TYPES.contains(element.getType())) {
                throw new ServiceException("不支持的标签字段：" + element.getType());
            }
            validateBox(element, widthMm, heightMm);
            if (element.getFontSizePt() == null) {
                element.setFontSizePt(new BigDecimal("7"));
            }
            if (element.getFontSizePt().compareTo(new BigDecimal("4")) < 0
                || element.getFontSizePt().compareTo(new BigDecimal("20")) > 0) {
                throw new ServiceException("标签元素字号必须在 4~20pt 之间");
            }
            if (StringUtils.isBlank(element.getAlign())) {
                element.setAlign("left");
            }
            if (!Set.of("left", "center", "right").contains(element.getAlign())) {
                throw new ServiceException("标签元素对齐方式仅支持 left/center/right");
            }
            if (element.getBold() == null) {
                element.setBold(false);
            }
            if (element.getShowLabel() == null) {
                element.setShowLabel(!TYPE_QRCODE.equals(element.getType())
                    && !TYPE_ITEM_BARCODE.equals(element.getType()));
            }
            if (TYPE_QRCODE.equals(element.getType())) {
                qrCount++;
                if (element.getW().compareTo(element.getH()) != 0) {
                    throw new ServiceException("二维码元素的宽和高必须相等");
                }
                if (element.getW().compareTo(new BigDecimal("5")) < 0) {
                    throw new ServiceException("二维码元素不能小于 5mm");
                }
                String errorCorrectionLevel = element.getErrorCorrectionLevel();
                if (StringUtils.isBlank(errorCorrectionLevel)) {
                    errorCorrectionLevel = "L";
                } else {
                    errorCorrectionLevel = errorCorrectionLevel.trim().toUpperCase(Locale.ROOT);
                }
                if (!Set.of("L", "M", "Q", "H").contains(errorCorrectionLevel)) {
                    throw new ServiceException("二维码纠错等级仅支持 L/M/Q/H");
                }
                element.setErrorCorrectionLevel(errorCorrectionLevel);
            }
            if (TYPE_ITEM_BARCODE.equals(element.getType())) {
                itemBarcodeCount++;
                if (element.getW().compareTo(new BigDecimal("15")) < 0
                    || element.getH().compareTo(new BigDecimal("5")) < 0) {
                    throw new ServiceException("单件码条码元素不能小于 15mm × 5mm");
                }
            }
        }
        if (qrCount == 0 && itemBarcodeCount == 0) {
            throw new ServiceException("标签设计至少需要一个溯源二维码或单件码条码");
        }
        return design;
    }

    public String toJson() {
        try {
            return OBJECT_MAPPER.writeValueAsString(this);
        } catch (Exception exception) {
            throw new ServiceException("标签设计序列化失败");
        }
    }

    private static void validateBox(Element element, BigDecimal widthMm, BigDecimal heightMm) {
        if (element.getX() == null || element.getY() == null
            || element.getW() == null || element.getH() == null
            || element.getX().compareTo(BigDecimal.ZERO) < 0
            || element.getY().compareTo(BigDecimal.ZERO) < 0
            || element.getW().compareTo(BigDecimal.ZERO) <= 0
            || element.getH().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ServiceException("标签元素坐标和宽高不合法");
        }
        if (element.getX().add(element.getW()).compareTo(widthMm) > 0
            || element.getY().add(element.getH()).compareTo(heightMm) > 0) {
            throw new ServiceException("标签元素越界，请调整到标签范围内");
        }
    }
}

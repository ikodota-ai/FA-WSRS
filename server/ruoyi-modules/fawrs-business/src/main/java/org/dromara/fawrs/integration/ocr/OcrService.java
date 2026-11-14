package org.dromara.fawrs.integration.ocr;

import java.math.BigDecimal;
import java.util.List;

/**
 * OCR 吊牌识别（M2 报销售边建档边报使用）
 */
public interface OcrService {

    /**
     * 识别吊牌图片，返回结构化草稿（不落库，人工核对后确认）
     */
    TagRecognition recognizeTag(byte[] image);

    /**
     * 吊牌识别结果草稿
     *
     * @param mock 是否 Mock 数据（前端提示"识别为模拟数据"）
     */
    record TagRecognition(String barcode, String productCode, String productName, String colorName,
                          List<String> sizeNames, BigDecimal retailPrice, String rawText, boolean mock) {
    }
}

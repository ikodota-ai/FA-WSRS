package org.dromara.fawrs.integration.ocr;

import org.dromara.common.core.exception.ServiceException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * OCR Mock：返回吊牌样例原文并走真实 TagParser 解析（无真实凭证时全链路开发用）
 */
@Service
@ConditionalOnProperty(name = "fawrs.integration.ocr.provider", havingValue = "mock", matchIfMissing = true)
public class MockOcrService implements OcrService {

    /** 吊牌样例原文（模拟百度 OCR 通用文字识别输出） */
    private static final String SAMPLE_RAW_TEXT =
        "货号：DEMO1001\n品名：Mock识别样例-休闲鞋\n颜色：黑色\n尺码：39-41\n零售价：¥199.00\n条码：6990000100018";

    @Override
    public TagRecognition recognizeTag(byte[] image) {
        if (image == null || image.length == 0) {
            throw new ServiceException("识别图片不能为空");
        }
        TagRecognition parsed = TagParser.parse(SAMPLE_RAW_TEXT);
        return new TagRecognition(parsed.barcode(), parsed.productCode(), parsed.productName(),
            parsed.colorName(), parsed.sizeNames(), parsed.retailPrice(), parsed.rawText(), true);
    }
}

package org.dromara.fawrs.integration.ocr;

import org.dromara.common.core.exception.ServiceException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * OCR 关闭态：明确提示未开通（区别于故障）
 */
@Service
@ConditionalOnProperty(name = "fawrs.integration.ocr.provider", havingValue = "disabled")
public class DisabledOcrService implements OcrService {

    @Override
    public TagRecognition recognizeTag(byte[] image) {
        throw new ServiceException("OCR 识别未开通，请手工录入商品资料", 501);
    }
}

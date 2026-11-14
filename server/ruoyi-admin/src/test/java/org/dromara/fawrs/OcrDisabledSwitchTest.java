package org.dromara.fawrs;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.ocr.DisabledOcrService;
import org.dromara.fawrs.integration.ocr.OcrService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mock 总开关切换验证：ocr.provider=disabled 时装配关闭态实现
 */
@SpringBootTest(properties = "fawrs.integration.ocr.provider=disabled")
@ActiveProfiles("test")
@Tag("dev")
class OcrDisabledSwitchTest {

    @Autowired
    private OcrService ocrService;

    @Test
    @DisplayName("切换 disabled：装配 DisabledOcrService 并明确提示未开通")
    void switchedToDisabled() {
        assertInstanceOf(DisabledOcrService.class, ocrService);
        ServiceException exception = assertThrows(ServiceException.class,
            () -> ocrService.recognizeTag("x".getBytes(StandardCharsets.UTF_8)));
        assertTrue(exception.getMessage().contains("未开通"));
    }
}

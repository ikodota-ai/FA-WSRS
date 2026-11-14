package org.dromara.fawrs.qrcode;

import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.service.QrcodeImportService;
import org.dromara.fawrs.qrcode.service.QrcodeSecretService;
import org.dromara.fawrs.qrcode.service.QrcodeSignService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 活码编码单元测试：序号定长/超位扩位、防伪 sign 固定向量（HMAC-SHA256 前 16 hex）、QR 内容格式
 */
@Tag("dev")
class QrcodeCodecTest {

    private final QrcodeSignService signService = new QrcodeSignService(
        new QrcodeSecretService(null, null) {
            @Override
            public String ensureSecret(String tenantId) {
                return "test-secret-1234";
            }
        },
        new IntegrationProperties());

    @Test
    @DisplayName("序号定长：不足补零 / 恰好 / 超位自动扩位（9999→10000）")
    void formatSeq() {
        assertEquals("0007", QrcodeImportService.formatSeq(7, 4));
        assertEquals("9999", QrcodeImportService.formatSeq(9999, 4));
        assertEquals("10000", QrcodeImportService.formatSeq(10000, 4), "超位扩位不截断");
        assertEquals("10001", QrcodeImportService.formatSeq(10001, 4));
        assertEquals("1", QrcodeImportService.formatSeq(1, 1));
    }

    @Test
    @DisplayName("防伪 sign 固定向量：HMAC-SHA256(唯一值+activityId, 密钥) 前 16 hex")
    void signFixedVector() {
        String sign = signService.sign("100001", "6900000000010001", 100L);
        assertEquals("461b934cabb9b229", sign);
        assertEquals("2e3aa1b3eefe479e", signService.sign("100001", "6900000000010001", 101L),
            "不同活动同码 sign 不同");
    }

    @Test
    @DisplayName("sign 校验：正签通过；改码/改活动/短签均不过")
    void verify() {
        String sign = signService.sign("100001", "V0001", 100L);
        assertTrue(signService.verify("100001", "V0001", 100L, sign));
        assertFalse(signService.verify("100001", "V0002", 100L, sign));
        assertFalse(signService.verify("100001", "V0001", 101L, sign));
        assertFalse(signService.verify("100001", "V0001", 100L, "abc"));
    }

    @Test
    @DisplayName("QR 内容：baseUrl?c=唯一值&s=sign")
    void qrContent() {
        String content = signService.qrContent("100001", "6900000000010001", 100L);
        assertEquals("http://127.0.0.1:8081/fawrs/qrcode/r?c=6900000000010001&s=461b934cabb9b229", content);
    }
}

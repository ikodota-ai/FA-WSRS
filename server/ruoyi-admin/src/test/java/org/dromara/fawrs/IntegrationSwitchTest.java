package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.integration.erp.DemoErpClient;
import org.dromara.fawrs.integration.erp.ErpClient;
import org.dromara.fawrs.integration.erp.ErpException;
import org.dromara.fawrs.integration.storage.FileStorage;
import org.dromara.fawrs.integration.storage.LocalDiskStorage;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.integration.mp.MpPlatformService;
import org.dromara.fawrs.integration.ocr.MockOcrService;
import org.dromara.fawrs.integration.ocr.OcrService;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.integration.sms.SmsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第三方集成 Mock 总开关测试（1.8）
 * 默认配置下：ocr/sms/pay/mp=mock，erp=demo，storage=local；Mock 行为可用；故障注入可配
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
class IntegrationSwitchTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";

    @Autowired
    private OcrService ocrService;
    @Autowired
    private SmsService smsService;
    @Autowired
    private PayService payService;
    @Autowired
    private MpPlatformService mpPlatformService;
    @Autowired
    private ErpClient erpClient;
    @Autowired
    private FileStorage fileStorage;
    @Autowired
    private IntegrationProperties properties;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("默认装配：各域 Mock/Demo/Local 实现就位")
    void defaultProvidersAreMocks() {
        assertInstanceOf(MockOcrService.class, ocrService);
        assertNotNull(smsService);
        assertNotNull(payService);
        assertNotNull(mpPlatformService);
        assertInstanceOf(DemoErpClient.class, erpClient);
        assertInstanceOf(LocalDiskStorage.class, fileStorage);
    }

    @Test
    @DisplayName("OCR Mock：返回标记 mock=true 的样例草稿")
    void ocrMockReturnsSample() {
        OcrService.TagRecognition result = ocrService.recognizeTag("fake-image".getBytes(StandardCharsets.UTF_8));
        assertTrue(result.mock());
        assertEquals("DEMO1001", result.productCode());
        assertEquals(new BigDecimal("199.00"), result.retailPrice());
        assertThrows(ServiceException.class, () -> ocrService.recognizeTag(new byte[0]));
    }

    @Test
    @DisplayName("Demo ERP：商品查询命中/未命中；销售单推送返回回写单号")
    void demoErpBehavior() {
        assertNotNull(erpClient.fetchProductByBarcode("ERP000000001"));
        assertNull(erpClient.fetchProductByBarcode("NO-SUCH-BARCODE"));

        ErpClient.ErpSaleOrder order = new ErpClient.ErpSaleOrder("SO-IT-001", "S001", LocalDate.now(),
            2, new BigDecimal("398.00"),
            List.of(new ErpClient.ErpSaleItem("690000000001", 2, new BigDecimal("199.00"), new BigDecimal("398.00"))));
        String erpOrderNo = erpClient.pushSaleOrder(order);
        assertTrue(erpOrderNo.startsWith("DEMO-ERP-"), "应返回 Demo ERP 回写单号：" + erpOrderNo);
    }

    @Test
    @DisplayName("Demo ERP 故障注入：开启后推送失败且自动复位")
    void demoErpFailInjection() {
        properties.getErp().getDemo().setFailNextPush(true);
        ErpClient.ErpSaleOrder order = new ErpClient.ErpSaleOrder("SO-IT-002", "S001", LocalDate.now(),
            1, new BigDecimal("199.00"), List.of());
        ErpException exception = assertThrows(ErpException.class, () -> erpClient.pushSaleOrder(order));
        assertTrue(exception.getMessage().contains("故障注入"));
        // 自动复位：下一次推送恢复正常
        assertTrue(erpClient.pushSaleOrder(order).startsWith("DEMO-ERP-"));
    }

    @Test
    @DisplayName("状态接口：返回各域 provider 与实现类（admin 登录访问）")
    void statusEndpoint() throws Exception {
        String loginBody = "{\"tenantId\":\"000000\",\"username\":\"admin\",\"password\":\"admin123\","
            + "\"clientId\":\"" + ADMIN_CLIENT_ID + "\",\"grantType\":\"password\"}";
        MvcResult login = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode loginRoot = objectMapper.readTree(login.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, loginRoot.get("code").asInt(), "admin 登录失败：" + loginRoot);
        String token = loginRoot.at("/data/access_token").asText();

        MvcResult status = mockMvc.perform(get("/fawrs/integration/status")
                .header("clientid", ADMIN_CLIENT_ID)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(status.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "状态接口失败：" + root);
        assertEquals("mock", root.at("/data/ocr/provider").asText());
        assertEquals("MockOcrService", root.at("/data/ocr/impl").asText());
        assertEquals("demo", root.at("/data/erp/provider").asText());
        assertEquals("DemoErpClient", root.at("/data/erp/impl").asText());
        assertEquals("local", root.at("/data/storage/provider").asText());
        assertEquals("LocalDiskStorage", root.at("/data/storage/impl").asText());
        assertTrue(root.at("/data/pay/available").asBoolean());
        assertTrue(root.at("/data/mp/available").asBoolean());
    }
}

package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeBatch;
import org.dromara.fawrs.qrcode.dto.QrcodeGenerateBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.service.QrcodeGenerateService;
import org.dromara.fawrs.qrcode.service.QrcodeSkuService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodePrintIntegrationTest {

    private static final String CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String TENANT_A = "100001";
    private static final String TENANT_B = "100002";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private QrcodeActivityMapper activityMapper;
    @Autowired
    private QrcodeGenerateService generateService;
    @Autowired
    private QrcodeSkuService skuService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String adminToken;
    private Long batchId;

    @Test
    void printHtmlContainsOneLabelPerCodeAndSkuSnapshot() throws Exception {
        long generatedBatchId = batchId();
        long templateId = createTemplate(40, 30, 2, 18, "qr_left",
            List.of("productCode", "colorName", "sizeName", "traceCode"), true);

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk())
            .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertEquals(2, countOccurrences(html, "class=\"label\""), html);
        assertTrue(html.contains("KX001"), html);
        assertTrue(html.contains("黑色"), html);
        assertTrue(html.contains("40码"), html);
        assertTrue(html.contains("SY0001"), html);
        assertTrue(html.contains("SY0002"), html);
        assertTrue(html.contains("@page"), html);
        assertTrue(html.contains("size: 40mm 30mm"), html);
        assertTrue(html.contains("data:image/png;base64,"), html);
    }

    @Test
    void legacyCodeWithoutBatchItemLinkUsesSameBatchSnapshot() throws Exception {
        long generatedBatchId = batchId();
        jdbcTemplate.update("update qrcode_unique_code set product_id = null, sku_id = null, batch_item_id = null "
            + "where batch_id = ?", generatedBatchId);
        jdbcTemplate.update("update sku_barcode set barcode = 'CHANGED-BARCODE' where id = 900001");
        long templateId = createTemplate(40, 30, 2, 18, "qr_left",
            List.of("productCode", "productName", "colorName", "sizeName", "traceCode"), true);

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk())
            .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertEquals(2, countOccurrences(html, "class=\"label\""), html);
        assertTrue(html.contains("测试运动鞋"), html);
        assertTrue(html.contains("黑色"), html);
        assertTrue(html.contains("40码"), html);
        assertTrue(html.contains("SY0001"), html);
        assertTrue(html.contains("SY0002"), html);
    }

    @Test
    void legacyCodeWithoutAnyBatchItemUsesCurrentProductByBarcodeForHtmlAndZip() throws Exception {
        long generatedBatchId = batchId();
        jdbcTemplate.update("delete from qrcode_batch_item where batch_id = ?", generatedBatchId);
        jdbcTemplate.update("update qrcode_unique_code set product_id = null, sku_id = null, batch_item_id = null "
            + "where batch_id = ?", generatedBatchId);
        long templateId = createTemplate(40, 30, 2, 18, "qr_left",
            List.of("productCode", "productName", "colorName", "sizeName", "traceCode"), true);

        MvcResult htmlResult = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk())
            .andReturn();
        String html = htmlResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(2, countOccurrences(html, "class=\"label\""), html);
        assertTrue(html.contains("测试运动鞋"), html);
        assertTrue(html.contains("SY0001"), html);

        MvcResult zipResult = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/label-images.zip")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk())
            .andReturn();
        byte[] zip = zipResult.getResponse().getContentAsByteArray();
        assertTrue(zip.length > 1000, "标签 ZIP 不应为空");
        assertArrayEquals(new byte[]{'P', 'K'}, java.util.Arrays.copyOf(zip, 2));
    }

    @Test
    void skuSelectionMatchesLegacyCodesByBarcodeWhenSkuIdIsNull() throws Exception {
        long generatedBatchId = batchId();
        jdbcTemplate.update("delete from qrcode_batch_item where batch_id = ?", generatedBatchId);
        jdbcTemplate.update("update qrcode_unique_code set product_id = null, sku_id = null, batch_item_id = null "
            + "where batch_id = ?", generatedBatchId);

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("skuId", "900001"))
            .andExpect(status().isOk())
            .andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertEquals(2, countOccurrences(html, "class=\"label\""), html);
        assertTrue(html.contains("SY0001"), html);
        assertTrue(html.contains("SY0002"), html);
    }

    @Test
    void printHtmlRequiresLoginEvenThoughPathEndsWithHtml() throws Exception {
        long generatedBatchId = batchId();

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html"))
            .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertTrue(body.contains("\"code\":401"), "未登录打印必须返回 401：" + body);
    }

    @Test
    void barcodeOptionsListEveryBarcodeWithStableId() throws Exception {
        jdbcTemplate.update("insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time) "
            + "values (900004, ?, 900001, '690000000011', 'code128', '0', now())", TENANT_A);

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/sku/options")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("keyword", "KX001")
                .param("pageNum", "1")
                .param("pageSize", "20"))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(200, root.get("code").asInt(), root.toString());
        assertEquals(3, root.at("/total").asInt(), "应按条码展开为 3 行：" + root);
        boolean foundSecond = false;
        for (JsonNode row : root.at("/rows")) {
            if ("690000000011".equals(row.at("/barcode").asText())) {
                foundSecond = true;
                assertEquals(900004L, row.at("/barcodeId").asLong(), row.toString());
                assertEquals(900001L, row.at("/skuId").asLong(), row.toString());
            }
        }
        assertTrue(foundSecond, "第二条码必须出现在选项中：" + root);
        assertEquals("690000000011", skuService.requireByBarcode("690000000011").barcode(),
            "Excel 按第二条码导入时也必须保存该条码快照");
    }

    @Test
    void generateRowsPersistsSelectedBarcodeAndRejectsForeignBarcode() throws Exception {
        long activityId = createActivity();
        long invalidActivityId = createActivity();
        jdbcTemplate.update("insert into sku_barcode (id, tenant_id, sku_id, barcode, barcode_type, is_primary, create_time) "
            + "values (900004, ?, 900001, '690000000011', 'code128', '0', now())", TENANT_A);

        String body = "{\"activityId\":" + activityId + ",\"items\":["
            + "{\"barcodeId\":900001,\"skuId\":900001,\"quantity\":1,\"seqLen\":4,\"batchName\":\"条码合并批次\"},"
            + "{\"barcodeId\":900004,\"skuId\":900001,\"quantity\":1,\"seqLen\":4,\"batchName\":\"条码合并批次\"}]}";
        MvcResult generated = mockMvc.perform(post("/fawrs/qrcode/batch/generate-rows")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(generated.getResponse().getContentAsByteArray());
        assertEquals(200, root.get("code").asInt(), root.toString());
        assertEquals(1, root.at("/data").size(), "相同批次名应合并：" + root);
        long newBatchId = root.at("/data/0/id").asLong();
        List<String> barcodes = jdbcTemplate.queryForList(
            "select barcode from qrcode_unique_code where batch_id = ? order by barcode", String.class, newBatchId);
        assertEquals(List.of("690000000001", "690000000011"), barcodes);

        long before = jdbcTemplate.queryForObject("select count(*) from qrcode_unique_code", Long.class);
        String foreignBody = "{\"activityId\":" + invalidActivityId + ",\"items\":["
            + "{\"barcodeId\":900003,\"skuId\":900001,\"quantity\":1,\"seqLen\":4,\"batchName\":\"非法批次\"}]}";
        MvcResult rejected = mockMvc.perform(post("/fawrs/qrcode/batch/generate-rows")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(foreignBody.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode error = objectMapper.readTree(rejected.getResponse().getContentAsByteArray());
        assertNotEquals(200, error.get("code").asInt(), error.toString());
        long after = jdbcTemplate.queryForObject("select count(*) from qrcode_unique_code", Long.class);
        assertEquals(before, after, "非法请求不能生成部分码");

        String duplicateBody = "{\"activityId\":" + invalidActivityId + ",\"items\":["
            + "{\"barcodeId\":900001,\"skuId\":900001,\"quantity\":1,\"seqLen\":4,\"batchName\":\"重复批次\"},"
            + "{\"barcodeId\":900001,\"skuId\":900001,\"quantity\":2,\"seqLen\":4,\"batchName\":\"重复批次\"}]}";
        MvcResult duplicate = mockMvc.perform(post("/fawrs/qrcode/batch/generate-rows")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(duplicateBody.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode duplicateError = objectMapper.readTree(duplicate.getResponse().getContentAsByteArray());
        assertNotEquals(200, duplicateError.get("code").asInt(), duplicateError.toString());
        long afterDuplicate = jdbcTemplate.queryForObject("select count(*) from qrcode_unique_code", Long.class);
        assertEquals(before, afterDuplicate, "重复条码不能生成码");
    }

    @Test
    void customDesignJsonRoundTripsAndInvalidLayoutsAreRejected() throws Exception {
        long templateId = createDesignTemplate(validDesignJson());

        MvcResult listResult = mockMvc.perform(get("/fawrs/qrcode/print-template/list")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken()))
            .andExpect(status().isOk()).andReturn();
        JsonNode list = objectMapper.readTree(listResult.getResponse().getContentAsByteArray());
        assertEquals(200, list.get("code").asInt(), list.toString());
        String storedDesign = null;
        for (JsonNode row : list.at("/data")) {
            if (row.at("/id").asLong() == templateId) {
                storedDesign = row.at("/designJson").asText();
            }
        }
        assertTrue(storedDesign != null && storedDesign.contains("productCode"), "设计 JSON 应原样保存：" + storedDesign);

        String outOfBounds = validDesignJson().replace("\"x\":21", "\"x\":39");
        assertInvalidDesign(outOfBounds, "越界");
        String missingQr = validDesignJson().replaceAll("\\{\\\"id\\\":\\\"qr\\\"[^}]+\\},?", "");
        assertInvalidDesign(missingQr, "二维码");
        String badAlign = validDesignJson().replace("\"align\":\"left\"", "\"align\":\"diagonal\"");
        assertInvalidDesign(badAlign, "对齐");
        String unknownType = validDesignJson().replace("\"type\":\"productCode\"", "\"type\":\"script\"");
        assertInvalidDesign(unknownType, "字段");
    }

    @Test
    void customDesignHtmlUsesAbsoluteMillimeterPositions() throws Exception {
        long generatedBatchId = batchId();
        long templateId = createDesignTemplate(validDesignJson());

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk()).andReturn();
        String html = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String compact = html.replaceAll("\\s+", "");

        assertTrue(compact.contains("position:absolute"), html);
        assertTrue(compact.contains("left:21mm"), html);
        assertTrue(compact.contains("top:3mm"), html);
        assertTrue(html.contains("KX001"), html);
        assertTrue(html.contains("data:image/png;base64,"), html);
    }

    @Test
    void labelImagesZipContainsTwoSizedPngs() throws Exception {
        long generatedBatchId = batchId();
        long templateId = createDesignTemplate(validDesignJson());

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/label-images.zip")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk()).andReturn();
        byte[] zipBytes = result.getResponse().getContentAsByteArray();
        int imageCount = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                assertTrue(entry.getName().endsWith(".png"), entry.getName());
                byte[] png = zip.readAllBytes();
                assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10},
                    java.util.Arrays.copyOf(png, 8));
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
                assertEquals(480, image.getWidth(), "40mm × 12px/mm");
                assertEquals(360, image.getHeight(), "30mm × 12px/mm");
                if (imageCount == 0) {
                    ImageIO.write(image, "png", new java.io.File("target/label-sample.png"));
                }
                imageCount++;
            }
        }
        assertEquals(2, imageCount, "应按批次内两枚码生成两张标签：" + new String(zipBytes, StandardCharsets.UTF_8));
    }

    @Test
    void itemOnlyBatchPrintsItemTextAndCode128AndLabelImages() throws Exception {
        long generatedBatchId = generateBatch(false, true);
        long templateId = createDesignTemplate(itemDesignJson());

        MvcResult htmlResult = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk()).andReturn();
        String html = htmlResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("data:image/png;base64,"), html);
        assertTrue(html.contains("单件码条码"), html);
        assertTrue(html.contains("690000000001-0001"), html);
        assertTrue(html.contains("690000000001-0002"), html);

        MvcResult zipResult = mockMvc.perform(get("/fawrs/qrcode/batch/" + generatedBatchId + "/label-images.zip")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .param("templateId", String.valueOf(templateId)))
            .andExpect(status().isOk()).andReturn();
        int imageCount = 0;
        try (ZipInputStream zip = new ZipInputStream(
            new ByteArrayInputStream(zipResult.getResponse().getContentAsByteArray()), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                assertTrue(entry.getName().startsWith("690000000001-"), entry.getName());
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(zip.readAllBytes()));
                assertEquals(480, image.getWidth());
                assertEquals(360, image.getHeight());
                if (imageCount == 0) {
                    ImageIO.write(image, "png", new java.io.File("target/item-label-sample.png"));
                }
                imageCount++;
            }
        }
        assertEquals(2, imageCount);
    }

    @Test
    void printRejectsTemplateCodeKindMissingFromBatch() throws Exception {
        long itemBatchId = generateBatch(false, true);
        long traceBatchId = generateBatch(true, false);
        long traceTemplateId = createDesignTemplate(validDesignJson());
        long itemTemplateId = createDesignTemplate(itemDesignJson());

        JsonNode itemWithQr = printError(itemBatchId, traceTemplateId, null, null);
        assertNotEquals(200, itemWithQr.get("code").asInt(), itemWithQr.toString());
        assertTrue(itemWithQr.get("msg").asText().contains("溯源二维码"), itemWithQr.toString());

        JsonNode traceWithItemBarcode = printError(traceBatchId, itemTemplateId, null, null);
        assertNotEquals(200, traceWithItemBarcode.get("code").asInt(), traceWithItemBarcode.toString());
        assertTrue(traceWithItemBarcode.get("msg").asText().contains("单件码"), traceWithItemBarcode.toString());
    }

    @Test
    void templateFromAnotherTenantIsRejected() throws Exception {
        long generatedBatchId = batchId();
        jdbcTemplate.update("insert into qrcode_print_template (tenant_id, name, width_mm, height_mm, margin_mm, "
            + "qr_size_mm, layout, font_size_pt, show_fields, is_default, create_time) "
            + "values (?, 'B模板', 40, 30, 2, 18, 'qr_left', 7, '[\"traceCode\"]', '0', now())", TENANT_B);
        Long templateId = jdbcTemplate.queryForObject("select id from qrcode_print_template where tenant_id = ?",
            Long.class, TENANT_B);

        JsonNode response = printError(generatedBatchId, templateId, null, null);
        assertEquals(404, response.get("code").asInt(), response.toString());
    }

    @Test
    void rejectsInvalidTemplateDimensionsAndOversizedQr() throws Exception {
        JsonNode small = saveTemplate(10, 30, 2, 8);
        assertNotEquals(200, small.get("code").asInt(), small.toString());
        assertTrue(small.get("msg").asText().contains("15"), small.toString());

        JsonNode largeQr = saveTemplate(40, 30, 2, 30);
        assertNotEquals(200, largeQr.get("code").asInt(), largeQr.toString());
        assertTrue(largeQr.get("msg").asText().contains("二维码"), largeQr.toString());
    }

    @Test
    void rejectsPrintRangeOverTwoThousand() throws Exception {
        long generatedBatchId = batchId();
        JsonNode response = printError(generatedBatchId, null, 1L, 3000L);
        assertNotEquals(200, response.get("code").asInt(), response.toString());
        assertTrue(response.get("msg").asText().contains("2000"), response.toString());
    }

    private long batchId() {
        if (batchId != null) {
            return batchId;
        }
        batchId = generateBatch(null, null);
        return batchId;
    }

    private long generateBatch(Boolean traceEnabled, Boolean itemEnabled) {
        jdbcTemplate.update("update qrcode_trace_sequence set current_value = 0 where id = 1");
        long activityId = createActivity();
        QrcodeGenerateBody body = new QrcodeGenerateBody();
        body.setActivityId(activityId);
        body.setBatchName("打印批次");
        body.setTraceEnabled(traceEnabled);
        body.setItemEnabled(itemEnabled);
        QrcodeGenerateBody.Item item = new QrcodeGenerateBody.Item();
        item.setSkuId(900001L);
        item.setQuantity(2);
        item.setSeqLen(4);
        body.setItems(List.of(item));
        QrcodeBatch batch = TenantHelper.dynamic(TENANT_A,
            () -> generateService.generate(TENANT_A, 900001L, body, null));
        return batch.getId();
    }

    private long createActivity() {
        return TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeActivity activity = new QrcodeActivity();
            activity.setTenantId(TENANT_A);
            activity.setName("打印测试活动");
            activity.setStatus(QrcodeActivity.STATUS_ENABLED);
            activity.setRewardRule("{\"type\":\"fixed\",\"amountFen\":100}");
            activity.setPerUserLimit(1);
            activity.setBudgetLimitFen(0L);
            activity.setBudgetUsedFen(0L);
            activity.setCreateTime(LocalDateTime.now());
            activityMapper.insert(activity);
            return activity.getId();
        });
    }

    private long createTemplate(int width, int height, int margin, int qrSize, String layout,
                                 List<String> fields, boolean normal) throws Exception {
        String json = objectMapper.createObjectNode()
            .put("name", "测试标签")
            .put("widthMm", width)
            .put("heightMm", height)
            .put("marginMm", margin)
            .put("qrSizeMm", qrSize)
            .put("layout", layout)
            .put("fontSizePt", 7)
            .put("showFields", objectMapper.writeValueAsString(fields))
            .put("footerText", "正品溯源")
            .put("isDefault", normal ? "1" : "0")
            .toString();
        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/print-template")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), root.toString());
        return root.at("/data").asLong();
    }

    private long createDesignTemplate(String designJson) throws Exception {
        String json = objectMapper.createObjectNode()
            .put("name", "可视化标签")
            .put("widthMm", 40)
            .put("heightMm", 30)
            .put("marginMm", 2)
            .put("qrSizeMm", 18)
            .put("layout", "qr_left")
            .put("fontSizePt", 7)
            .put("showFields", "[\"productCode\"]")
            .put("footerText", "正品溯源")
            .put("isDefault", "0")
            .put("designJson", designJson)
            .toString();
        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/print-template")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(200, root.get("code").asInt(), root.toString());
        return root.at("/data").asLong();
    }

    private void assertInvalidDesign(String designJson, String expectedMessage) throws Exception {
        String json = objectMapper.createObjectNode()
            .put("name", "非法可视化标签")
            .put("widthMm", 40)
            .put("heightMm", 30)
            .put("marginMm", 2)
            .put("qrSizeMm", 18)
            .put("layout", "qr_left")
            .put("fontSizePt", 7)
            .put("showFields", "[\"productCode\"]")
            .put("isDefault", "0")
            .put("designJson", designJson)
            .toString();
        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/print-template")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsByteArray());
        assertNotEquals(200, root.get("code").asInt(), root.toString());
        assertTrue(root.get("msg").asText().contains(expectedMessage), root.toString());
    }

    private String validDesignJson() {
        return "{\"version\":1,\"elements\":["
            + "{\"id\":\"qr\",\"type\":\"qrcode\",\"x\":2,\"y\":3,\"w\":17,\"h\":17,\"fontSizePt\":7,\"bold\":false,\"align\":\"left\"},"
            + "{\"id\":\"productCode\",\"type\":\"productCode\",\"x\":21,\"y\":3,\"w\":17,\"h\":4,\"fontSizePt\":7,\"bold\":true,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"colorName\",\"type\":\"colorName\",\"x\":21,\"y\":8,\"w\":17,\"h\":4,\"fontSizePt\":6.5,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"sizeName\",\"type\":\"sizeName\",\"x\":21,\"y\":13,\"w\":17,\"h\":4,\"fontSizePt\":6.5,\"align\":\"left\",\"showLabel\":true},"
            + "{\"id\":\"traceCode\",\"type\":\"traceCode\",\"x\":2,\"y\":22,\"w\":36,\"h\":4,\"fontSizePt\":6,\"bold\":true,\"align\":\"left\",\"showLabel\":true}"
            + "]}";
    }

    private String itemDesignJson() {
        return "{\"version\":1,\"elements\":["
            + "{\"id\":\"itemBarcode\",\"type\":\"itemBarcode\",\"x\":2,\"y\":3,\"w\":34,\"h\":10,\"fontSizePt\":7,\"align\":\"left\"},"
            + "{\"id\":\"itemCode\",\"type\":\"itemCode\",\"x\":2,\"y\":15,\"w\":36,\"h\":4,\"fontSizePt\":7,\"bold\":true,\"align\":\"left\",\"showLabel\":false},"
            + "{\"id\":\"productCode\",\"type\":\"productCode\",\"x\":2,\"y\":21,\"w\":36,\"h\":4,\"fontSizePt\":7,\"align\":\"left\",\"showLabel\":true}"
            + "]}";
    }

    private JsonNode saveTemplate(int width, int height, int margin, int qrSize) throws Exception {
        String json = "{\"name\":\"非法模板\",\"widthMm\":" + width + ",\"heightMm\":" + height
            + ",\"marginMm\":" + margin + ",\"qrSizeMm\":" + qrSize
            + ",\"layout\":\"qr_left\",\"fontSizePt\":7,\"showFields\":\"[\\\"traceCode\\\"]\","
            + "\"isDefault\":\"0\"}";
        MvcResult result = mockMvc.perform(post("/fawrs/qrcode/print-template")
                .header("clientid", CLIENT_ID)
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode printError(long generatedBatchId, Long templateId, Long seqStart, Long seqEnd) throws Exception {
        var request = get("/fawrs/qrcode/batch/" + generatedBatchId + "/print.html")
            .header("clientid", CLIENT_ID)
            .header("Authorization", "Bearer " + adminToken());
        if (templateId != null) {
            request.param("templateId", String.valueOf(templateId));
        }
        if (seqStart != null) {
            request.param("seqStart", String.valueOf(seqStart));
        }
        if (seqEnd != null) {
            request.param("seqEnd", String.valueOf(seqEnd));
        }
        MvcResult result = mockMvc.perform(request).andReturn();
        String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(content);
    }

    private String adminToken() throws Exception {
        if (adminToken != null) {
            return adminToken;
        }
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(("{\"tenantId\":\"" + TENANT_A + "\",\"username\":\"csa\",\"password\":\"123456\","
                    + "\"clientId\":\"" + CLIENT_ID + "\",\"grantType\":\"password\"}")
                    .getBytes(StandardCharsets.UTF_8)))
            .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(200, root.get("code").asInt(), "登录失败：" + root);
        adminToken = root.at("/data/access_token").asText();
        return adminToken;
    }

    private int countOccurrences(String text, String token) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(token, index)) >= 0) {
            count++;
            index += token.length();
        }
        return count;
    }
}

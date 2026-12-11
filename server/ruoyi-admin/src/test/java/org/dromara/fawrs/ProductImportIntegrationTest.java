package org.dromara.fawrs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-product-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-product-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ProductImportIntegrationTest {

    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";
    private static final String[] HEADERS = {
        "品牌", "货号", "品名", "颜色", "尺码", "条码", "吊牌价",
        "大类", "小类", "年份", "季节", "系列", "波段", "面料"
    };

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void sameCodeCanExistUnderDifferentBrandsAndExtensionsRoundTrip() throws Exception {
        String token = login("100001", "csa", "123456");
        JsonNode first = saveProduct(token, productJson(
            "品牌A", "KX-BRAND", "商品A", "大类A", "小类A", "系列A", "波段A", "690100000001"));
        JsonNode second = saveProduct(token, productJson(
            "品牌B", "KX-BRAND", "商品B", "大类B", "小类B", "系列B", "波段B", "690100000002"));
        assertEquals(200, first.get("code").asInt(), first.toString());
        assertEquals(200, second.get("code").asInt(), second.toString());

        JsonNode detail = call(token, "GET", "/fawrs/product/" + second.at("/data").asLong(), null);
        assertEquals(200, detail.get("code").asInt(), detail.toString());
        assertEquals("小类B", detail.at("/data/product/subcategory").asText());
        assertEquals("系列B", detail.at("/data/product/series").asText());
        assertEquals("波段B", detail.at("/data/product/wave").asText());
    }

    @Test
    void templateHasFixedFourteenColumns() throws Exception {
        String token = login("100001", "csa", "123456");
        MvcResult response = mockMvc.perform(get("/fawrs/product/import/template")
                .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andReturn();
        assertTrue(response.getResponse().getContentType()
            .startsWith("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        try (Workbook workbook = WorkbookFactory.create(
            new ByteArrayInputStream(response.getResponse().getContentAsByteArray()))) {
            Row header = workbook.getSheetAt(0).getRow(0);
            assertEquals(14, header.getLastCellNum());
            for (int index = 0; index < HEADERS.length; index++) {
                assertEquals(HEADERS[index], header.getCell(index).getStringCellValue());
            }
        }
    }

    @Test
    void emptyWorkbookReturnsBusinessError() throws Exception {
        String token = login("100001", "csa", "123456");
        JsonNode result = importExcel(token, buildExcel(List.of()));
        assertNotEquals(200, result.get("code").asInt(), result.toString());
        assertEquals("Excel 中没有商品数据", result.get("msg").asText());
    }

    @Test
    void importsMultipleProductsSkusAndBarcodes() throws Exception {
        String token = login("100001", "csa", "123456");
        JsonNode result = importExcel(token, buildExcel(List.of(
            productRow("品牌A", "KX-IMPORT-A", "黑色", "40", "690200000001"),
            productRow("品牌A", "KX-IMPORT-A", "黑色", "40", "690200000002"),
            productRow("品牌A", "KX-IMPORT-A", "黑色", "41", "690200000003"),
            productRow("品牌A", "KX-IMPORT-B", "白色", "42", "690200000004")
        )));

        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(4, result.at("/data/total").asInt());
        assertEquals(4, result.at("/data/success").asInt());
        assertEquals(0, result.at("/data/failure").asInt());
        assertEquals(2, count("select count(*) from product where tenant_id = ?", "100001"));
        assertEquals(3, count("select count(*) from product_sku where tenant_id = ?", "100001"));
        assertEquals(4, count("select count(*) from sku_barcode where tenant_id = ?", "100001"));

        Long productAId = jdbcTemplate.queryForObject(
            "select id from product where tenant_id = '100001' and brand = '品牌A' and code = 'KX-IMPORT-A'", Long.class);
        assertEquals(2, count("select count(*) from sku_barcode b join product_sku s on s.id = b.sku_id "
            + "where s.product_id = ? and b.is_primary = '1'", productAId));
        assertEquals(1, count("select count(*) from sku_barcode b join product_sku s on s.id = b.sku_id "
            + "where s.product_id = ? and b.is_primary = '0'", productAId));
        Map<String, Object> product = jdbcTemplate.queryForMap("select * from product where id = ?", productAId);
        assertEquals("excel", product.get("source"));
        assertEquals("小类-KX-IMPORT-A", product.get("subcategory"));
        assertEquals("系列-KX-IMPORT-A", product.get("series"));
        assertEquals("波段-KX-IMPORT-A", product.get("wave"));
    }

    @Test
    void missingRequiredFieldsReportRowAndDoNotWrite() throws Exception {
        String token = login("100001", "csa", "123456");
        for (int column = 0; column < 6; column++) {
            String code = "KX-REQUIRED-" + column;
            List<String> row = new ArrayList<>(productRow("品牌A", code, "黑色", "40", "69030000000" + column));
            row.set(column, "  ");
            JsonNode result = importExcel(token, buildExcel(List.of(row)));
            assertEquals(200, result.get("code").asInt(), HEADERS[column] + "：" + result);
            assertEquals(0, result.at("/data/success").asInt(), HEADERS[column]);
            assertEquals(1, result.at("/data/failure").asInt(), HEADERS[column]);
            assertEquals(2, result.at("/data/errors/0/rowNumber").asInt(), HEADERS[column]);
            assertTrue(result.at("/data/errors/0/message").asText().contains(HEADERS[column]),
                HEADERS[column] + "：" + result);
            assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code = ?", code));
        }
    }

    @Test
    void validationUsesActualExcelRowAfterBlankLine() throws Exception {
        String token = login("100001", "csa", "123456");
        List<String> invalid = new ArrayList<>(productRow("品牌A", "KX-ROW", "黑色", "40", "690300000010"));
        invalid.set(2, "");
        JsonNode result = importExcel(token, buildExcel(Arrays.asList(null, invalid)));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(1, result.at("/data/failure").asInt());
        assertEquals(3, result.at("/data/errors/0/rowNumber").asInt(), result.toString());
    }

    @Test
    void invalidPricesReturnRowErrorsInsteadOfDatabaseErrors() throws Exception {
        String token = login("100001", "csa", "123456");
        List<String> negative = new ArrayList<>(productRow("品牌A", "KX-PRICE-NEG", "黑色", "40", "690400000001"));
        negative.set(6, "-1");
        List<String> scale = new ArrayList<>(productRow("品牌A", "KX-PRICE-SCALE", "黑色", "40", "690400000002"));
        scale.set(6, "1.234");
        List<String> overflow = new ArrayList<>(productRow("品牌A", "KX-PRICE-MAX", "黑色", "40", "690400000003"));
        overflow.set(6, "10000000000.00");
        List<String> notNumber = new ArrayList<>(productRow("品牌A", "KX-PRICE-NAN", "黑色", "40", "690400000004"));
        notNumber.set(6, "abc");

        JsonNode result = importExcel(token, buildExcel(List.of(negative, scale, overflow, notNumber)));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(0, result.at("/data/success").asInt());
        assertEquals(4, result.at("/data/failure").asInt(), result.toString());
        for (int index = 0; index < 4; index++) {
            assertEquals(index + 2, result.at("/data/errors/" + index + "/rowNumber").asInt());
            assertTrue(result.at("/data/errors/" + index + "/message").asText().contains("吊牌价"), result.toString());
        }
        assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code like 'KX-PRICE-%'"));
    }

    @Test
    void overlongTextFieldsReportTheirColumn() throws Exception {
        String token = login("100001", "csa", "123456");
        int[] limits = {64, 64, 128, 32, 32, 64, 0, 64, 64, 16, 16, 64, 64, 128};
        int[] columns = {0, 1, 2, 3, 4, 5, 7, 8, 9, 10, 11, 12, 13};
        for (int column : columns) {
            String code = column == 1 ? "KX-LENGTH" : "KX-LENGTH-" + column;
            List<String> row = new ArrayList<>(productRow("品牌A", code, "黑色", "40", "6904000001" + column));
            row.set(column, "长".repeat(limits[column] + 1));
            JsonNode result = importExcel(token, buildExcel(List.of(row)));
            assertEquals(200, result.get("code").asInt(), HEADERS[column] + "：" + result);
            assertEquals(1, result.at("/data/failure").asInt(), HEADERS[column]);
            assertTrue(result.at("/data/errors/0/message").asText().contains(HEADERS[column]), result.toString());
            assertTrue(result.at("/data/errors/0/message").asText().contains("长度"), result.toString());
        }
        assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code like 'KX-LENGTH%'"));
    }

    @Test
    void existingProductIsNeverOverwrittenOrExtended() throws Exception {
        String token = login("100001", "csa", "123456");
        JsonNode created = importExcel(token, buildExcel(List.of(
            productRow("品牌A", "KX-EXISTING", "黑色", "40", "690500000001"))));
        assertEquals(1, created.at("/data/success").asInt(), created.toString());
        List<String> changed = new ArrayList<>(productRow("品牌A", "KX-EXISTING", "白色", "41", "690500000002"));
        changed.set(2, "不应覆盖的品名");

        JsonNode result = importExcel(token, buildExcel(List.of(changed)));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(0, result.at("/data/success").asInt());
        assertEquals(1, result.at("/data/failure").asInt());
        assertTrue(result.at("/data/errors/0/message").asText().contains("商品已存在"), result.toString());
        assertEquals("品名-KX-EXISTING", jdbcTemplate.queryForObject(
            "select name from product where tenant_id = '100001' and code = 'KX-EXISTING'", String.class));
        assertEquals(1, count("select count(*) from product where tenant_id = '100001' and code = 'KX-EXISTING'"));
        assertEquals(1, count("select count(*) from product_sku s join product p on p.id = s.product_id "
            + "where p.tenant_id = '100001' and p.code = 'KX-EXISTING'"));
        assertEquals(0, count("select count(*) from sku_barcode where tenant_id = '100001' and barcode = '690500000002'"));
    }

    @Test
    void existingBarcodeRollsBackOnlyItsSkuGroup() throws Exception {
        String token = login("100001", "csa", "123456");
        JsonNode created = importExcel(token, buildExcel(List.of(
            productRow("品牌A", "KX-BARCODE-SEED", "黑色", "40", "690500000011"))));
        assertEquals(1, created.at("/data/success").asInt(), created.toString());

        JsonNode result = importExcel(token, buildExcel(List.of(
            productRow("品牌A", "KX-BARCODE-VALID", "黑色", "40", "690500000012"),
            productRow("品牌A", "KX-BARCODE-CONFLICT", "白色", "41", "690500000011")
        )));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(1, result.at("/data/success").asInt());
        assertEquals(1, result.at("/data/failure").asInt());
        assertEquals(3, result.at("/data/errors/0/rowNumber").asInt(), result.toString());
        assertTrue(result.at("/data/errors/0/message").asText().contains("条码已存在"), result.toString());
        assertEquals(1, count("select count(*) from product where tenant_id = '100001' and code = 'KX-BARCODE-VALID'"));
        assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code = 'KX-BARCODE-CONFLICT'"));
        assertEquals(2, count("select count(*) from product where tenant_id = '100001'"));
    }

    @Test
    void crossSkuDuplicateBarcodeRejectsAffectedGroups() throws Exception {
        String token = login("100001", "csa", "123456");
        JsonNode result = importExcel(token, buildExcel(List.of(
            productRow("品牌A", "KX-DUP-CROSS", "黑色", "40", "690600000001"),
            productRow("品牌A", "KX-DUP-CROSS", "黑色", "41", "690600000001")
        )));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(0, result.at("/data/success").asInt());
        assertEquals(2, result.at("/data/failure").asInt(), result.toString());
        assertTrue(result.at("/data/errors/0/message").asText().contains("不同 SKU"), result.toString());
        assertTrue(result.at("/data/errors/1/message").asText().contains("不同 SKU"), result.toString());
        assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code = 'KX-DUP-CROSS'"));
    }

    @Test
    void inconsistentProductAttributesRejectWholeProduct() throws Exception {
        String token = login("100001", "csa", "123456");
        List<String> first = productRow("品牌A", "KX-INCONSISTENT", "黑色", "40", "690600000011");
        List<String> second = new ArrayList<>(productRow("品牌A", "KX-INCONSISTENT", "黑色", "41", "690600000012"));
        second.set(2, "另一个品名");
        JsonNode result = importExcel(token, buildExcel(List.of(first, second)));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(0, result.at("/data/success").asInt());
        assertEquals(2, result.at("/data/failure").asInt(), result.toString());
        assertTrue(result.at("/data/errors/0/message").asText().contains("资料不一致"), result.toString());
        assertTrue(result.at("/data/errors/1/message").asText().contains("资料不一致"), result.toString());
        assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code = 'KX-INCONSISTENT'"));
    }

    @Test
    void exactDuplicateRowsAreSkipped() throws Exception {
        String token = login("100001", "csa", "123456");
        List<String> row = productRow("品牌A", "KX-DUP-SAME", "黑色", "40", "690600000021");
        JsonNode result = importExcel(token, buildExcel(List.of(row, row)));
        assertEquals(200, result.get("code").asInt(), result.toString());
        assertEquals(2, result.at("/data/total").asInt());
        assertEquals(1, result.at("/data/success").asInt());
        assertEquals(0, result.at("/data/failure").asInt());
        assertEquals(1, result.at("/data/skipped").asInt());
        assertEquals(1, count("select count(*) from product where tenant_id = '100001' and code = 'KX-DUP-SAME'"));
        assertEquals(1, count("select count(*) from sku_barcode where tenant_id = '100001' and barcode = '690600000021'"));
    }

    @Test
    void sameProductAndBarcodeCanExistInDifferentTenants() throws Exception {
        String tokenA = login("100001", "csa", "123456");
        String tokenB = login("100002", "csb", "123456");
        List<String> row = productRow("品牌A", "KX-TENANT", "黑色", "40", "690700000001");
        assertEquals(1, importExcel(tokenA, buildExcel(List.of(row))).at("/data/success").asInt());
        assertEquals(1, importExcel(tokenB, buildExcel(List.of(row))).at("/data/success").asInt());

        assertEquals(1, count("select count(*) from product where tenant_id = '100001' and code = 'KX-TENANT'"));
        assertEquals(1, count("select count(*) from product where tenant_id = '100002' and code = 'KX-TENANT'"));
        assertEquals(1, count("select count(*) from sku_barcode where tenant_id = '100002' and barcode = '690700000001'"));
        JsonNode pageB = call(tokenB, "GET", "/fawrs/product/list?keyword=KX-TENANT&pageNum=1&pageSize=10", null);
        assertEquals(1, pageB.at("/total").asInt(), pageB.toString());
        assertEquals("100002", pageB.at("/rows/0/tenantId").asText(), pageB.toString());
    }

    @Test
    void productImportRequiresProductPermission() throws Exception {
        String token = login("100001", "itproduct", "123456");
        assertEquals(403, call(token, "GET", "/fawrs/product/list", null).get("code").asInt());
        assertEquals(403, call(token, "GET", "/fawrs/product/import/template", null).get("code").asInt());
        JsonNode result = importExcel(token, buildExcel(List.of(
            productRow("品牌A", "KX-NO-PERMISSION", "黑色", "40", "690700000011"))));
        assertEquals(403, result.get("code").asInt(), result.toString());
        assertEquals(0, count("select count(*) from product where tenant_id = '100001' and code = 'KX-NO-PERMISSION'"));
    }

    @Test
    void blankOptionalFieldsAreAcceptedAndPriceDefaultsToZero() throws Exception {
        String token = login("100001", "csa", "123456");
        List<String> row = new ArrayList<>(productRow("品牌A", "KX-OPTIONAL", "黑色", "40", "690700000021"));
        for (int column = 6; column < HEADERS.length; column++) {
            row.set(column, "  ");
        }
        JsonNode result = importExcel(token, buildExcel(List.of(row)));
        assertEquals(1, result.at("/data/success").asInt(), result.toString());
        Map<String, Object> product = jdbcTemplate.queryForMap(
            "select * from product where tenant_id = '100001' and code = 'KX-OPTIONAL'");
        assertEquals(0, ((BigDecimal) product.get("retail_price")).compareTo(BigDecimal.ZERO));
        assertEquals("", product.get("category"));
        assertEquals("", product.get("subcategory"));
        assertEquals("", product.get("series"));
        assertEquals("", product.get("wave"));
        assertEquals("", product.get("fabric"));
    }

    @Test
    void equivalentPriceScaleDoesNotMakeProductInconsistent() throws Exception {
        String token = login("100001", "csa", "123456");
        List<String> first = new ArrayList<>(productRow("品牌A", "KX-PRICE-SAME", "黑色", "40", "690700000031"));
        List<String> second = new ArrayList<>(productRow("品牌A", "KX-PRICE-SAME", "黑色", "41", "690700000032"));
        first.set(6, "199.0");
        second.set(6, "199.00");
        JsonNode result = importExcel(token, buildExcel(List.of(first, second)));
        assertEquals(2, result.at("/data/success").asInt(), result.toString());
        assertEquals(0, result.at("/data/failure").asInt(), result.toString());
    }

    private String login(String tenantId, String username, String password) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tenantId", tenantId);
        body.put("username", username);
        body.put("password", password);
        body.put("clientId", ADMIN_CLIENT_ID);
        body.put("grantType", "password");
        MvcResult result = mockMvc.perform(post("/auth/login")
                .header("clientid", ADMIN_CLIENT_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk()).andReturn();
        JsonNode root = readJson(result);
        assertEquals(200, root.at("/code").asInt(), "管理员登录失败：" + root);
        return root.at("/data/access_token").asText();
    }

    private JsonNode saveProduct(String token, String body) throws Exception {
        return call(token, "POST", "/fawrs/product", body);
    }

    private JsonNode importExcel(String token, byte[] excel) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "products.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", excel);
        MvcResult result = mockMvc.perform(multipart("/fawrs/product/import").file(file)
                .header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token))
            .andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private byte[] buildExcel(List<List<String>> rows) throws Exception {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("商品导入");
            Row header = sheet.createRow(0);
            for (int index = 0; index < HEADERS.length; index++) {
                header.createCell(index).setCellValue(HEADERS[index]);
            }
            for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
                List<String> values = rows.get(rowIndex);
                if (values == null) {
                    continue;
                }
                Row row = sheet.createRow(rowIndex + 1);
                for (int column = 0; column < values.size(); column++) {
                    row.createCell(column).setCellValue(values.get(column));
                }
            }
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private List<String> productRow(String brand, String code, String color, String size, String barcode) {
        return List.of(brand, code, "品名-" + code, color, size, barcode, "199.00", "大类-" + code,
            "小类-" + code, "2026", "春", "系列-" + code, "波段-" + code, "织物");
    }

    private int count(String sql, Object... args) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private JsonNode call(String token, String method, String uri, String body) throws Exception {
        var request = switch (method) {
            case "GET" -> get(uri);
            case "POST" -> post(uri);
            default -> throw new IllegalArgumentException(method);
        };
        request.header("clientid", ADMIN_CLIENT_ID).header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return readJson(result);
    }

    private String productJson(String brand, String code, String name, String category,
                               String subcategory, String series, String wave, String barcode) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("brand", brand);
        body.put("code", code);
        body.put("name", name);
        body.put("category", category);
        body.put("subcategory", subcategory);
        body.put("series", series);
        body.put("wave", wave);
        body.put("retailPrice", "199.00");
        Map<String, Object> sku = new LinkedHashMap<>();
        sku.put("colorCode", "黑色");
        sku.put("colorName", "黑色");
        sku.put("sizeCode", "40");
        sku.put("sizeName", "40");
        sku.put("barcodes", List.of(Map.of("barcode", barcode, "barcodeType", "code128", "isPrimary", "1")));
        body.put("skus", List.of(sku));
        return objectMapper.writeValueAsString(body);
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}

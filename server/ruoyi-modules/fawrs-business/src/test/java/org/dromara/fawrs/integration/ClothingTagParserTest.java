package org.dromara.fawrs.integration;

import org.dromara.fawrs.integration.ocr.OcrService;
import org.dromara.fawrs.integration.ocr.TagParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 吊牌解析器多样本单测（PRD 4.2：条码/货号/品名/颜色/尺码/吊牌价；字段缺失不报错）
 */
@Tag("dev")
class ClothingTagParserTest {

    @Test
    @DisplayName("样本A：标准多行吊牌（全字段 + 尺码范围展开 + 13位条码）")
    void standardTag() {
        String raw = "货号：KX2024A\n品名：休闲运动鞋\n颜色：黑色\n尺码：39-41\n零售价：¥299.00\n条码：6901234567890";
        OcrService.TagRecognition tag = TagParser.parse(raw);
        assertEquals("6901234567890", tag.barcode());
        assertEquals("KX2024A", tag.productCode());
        assertEquals("休闲运动鞋", tag.productName());
        assertEquals("黑色", tag.colorName());
        assertEquals(List.of("39", "40", "41"), tag.sizeNames());
        assertEquals(new BigDecimal("299.00"), tag.retailPrice());
    }

    @Test
    @DisplayName("样本B：英文冒号单行混排 + 逗号尺码 + ￥价格")
    void singleLineMixed() {
        String raw = "货号:A102 品名:跑步鞋 颜色:白 尺码:40,41,42 吊牌价￥399";
        OcrService.TagRecognition tag = TagParser.parse(raw);
        assertEquals("A102", tag.productCode());
        assertEquals("跑步鞋", tag.productName());
        assertEquals("白", tag.colorName());
        assertEquals(List.of("40", "41", "42"), tag.sizeNames());
        assertEquals(new BigDecimal("399"), tag.retailPrice());
    }

    @Test
    @DisplayName("样本C：款号/商品名称/规格别名 + 均码 + RMB 价格")
    void aliasFields() {
        String raw = "款号：D-77\n商品名称：棒球帽\n颜色：藏青\n规格：均码\n价格 RMB 89.00";
        OcrService.TagRecognition tag = TagParser.parse(raw);
        assertEquals("D-77", tag.productCode());
        assertEquals("棒球帽", tag.productName());
        assertEquals("藏青", tag.colorName());
        assertEquals(List.of("均码"), tag.sizeNames());
        assertEquals(new BigDecimal("89.00"), tag.retailPrice());
    }

    @Test
    @DisplayName("样本D：缺字段不报错（只识别出品名与裸 ¥ 价格）")
    void missingFields() {
        String raw = "女式针织衫\n¥159.00";
        OcrService.TagRecognition tag = TagParser.parse(raw);
        assertNull(tag.barcode());
        assertNull(tag.productCode());
        assertNull(tag.colorName());
        assertTrue(tag.sizeNames().isEmpty());
        assertEquals(new BigDecimal("159.00"), tag.retailPrice());
    }

    @Test
    @DisplayName("样本E：8位条码 + 字母尺码 S + 一位小数价格")
    void shortBarcodeAndLetterSize() {
        String raw = "条码 12345678\n品名：纯棉T恤\n色：白\n尺码：S\n售价：¥79.9";
        OcrService.TagRecognition tag = TagParser.parse(raw);
        assertEquals("12345678", tag.barcode());
        assertEquals("纯棉T恤", tag.productName());
        assertEquals("白", tag.colorName());
        assertEquals(List.of("S"), tag.sizeNames());
        assertEquals(new BigDecimal("79.9"), tag.retailPrice());
    }

    @Test
    @DisplayName("样本F：条形码标注 + 顿号分隔尺码 + 波浪号范围")
    void barcodeLabelAndWaveRange() {
        String raw = "条形码:6909876543217\n品名：板鞋\n颜色：米白\n码数：35、36、38～40\n定价：¥259";
        OcrService.TagRecognition tag = TagParser.parse(raw);
        assertEquals("6909876543217", tag.barcode());
        assertEquals(List.of("35", "36", "38", "39", "40"), tag.sizeNames());
        assertEquals(new BigDecimal("259"), tag.retailPrice());
    }
}

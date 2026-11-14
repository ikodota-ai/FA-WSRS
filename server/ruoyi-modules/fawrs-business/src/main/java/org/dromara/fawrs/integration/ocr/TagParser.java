package org.dromara.fawrs.integration.ocr;

import org.dromara.common.core.utils.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 鞋服吊牌文本解析器：OCR 原文 → 结构化草稿（条码/货号/品名/颜色/尺码/吊牌价）
 * 字段缺失不报错，返回 null/空，由人工在草稿页补全（PRD 4.2：识别结果必须经人工核对）
 */
public class TagParser {

    /** 显式标注的条码（条码/条形码/BarCode/条码号） */
    private static final Pattern BARCODE_LABELED = Pattern.compile(
        "(?:条形码|条码号|条码|bar\\s*code)\\s*[:：]?\\s*(\\d{8,14})", Pattern.CASE_INSENSITIVE);
    /** 裸数字串：优先 13 位（EAN-13），退而 12/8 位 */
    private static final Pattern BARCODE_BARE = Pattern.compile("(?<!\\d)(\\d{13}|\\d{12}|\\d{8})(?!\\d)");

    private static final Pattern PRODUCT_CODE = Pattern.compile(
        "(?:货号|款号|编号|货\\s*号)\\s*[:：]?\\s*([A-Za-z0-9][A-Za-z0-9\\-_/]{1,31})");

    private static final Pattern PRODUCT_NAME = Pattern.compile(
        "(?:商品名称|品名|名称|款名)\\s*[:：]?\\s*([\\u4e00-\\u9fa5A-Za-z0-9（）()·\\-]{2,32})");

    private static final Pattern COLOR = Pattern.compile(
        "颜色\\s*[:：]?\\s*([\\u4e00-\\u9fa5]{1,8})");
    private static final Pattern COLOR_SHORT = Pattern.compile(
        "(?<!颜)色\\s*[:：]\\s*([\\u4e00-\\u9fa5]{1,8})");

    private static final Pattern SIZE = Pattern.compile(
        "(?:尺码|码数|规格|(?<![条形])码)\\s*[:：]?\\s*([0-9A-Za-z\\u4e00-\\u9fa5,，、/\\-~～]{1,24})");

    private static final Pattern PRICE_LABELED = Pattern.compile(
        "(?:零售价|吊牌价|价格|售价|定价)\\s*[:：]?\\s*(?:RMB|rmb|[¥￥])?\\s*(\\d+(?:\\.\\d{1,2})?)");
    private static final Pattern PRICE_BARE = Pattern.compile(
        "[¥￥]\\s*(\\d+(?:\\.\\d{1,2})?)");

    private TagParser() {
    }

    /**
     * 解析 OCR 原文（多行文本），生成识别草稿
     */
    public static OcrService.TagRecognition parse(String rawText) {
        String text = rawText == null ? "" : rawText;
        String barcode = findBarcode(text);
        String productCode = find(PRODUCT_CODE, text);
        String productName = find(PRODUCT_NAME, text);
        String colorName = find(COLOR, text);
        if (StringUtils.isBlank(colorName)) {
            colorName = find(COLOR_SHORT, text);
        }
        List<String> sizeNames = parseSizes(find(SIZE, text));
        BigDecimal retailPrice = findPrice(text);
        return new OcrService.TagRecognition(barcode, productCode, productName, colorName,
            sizeNames, retailPrice, text, false);
    }

    private static String findBarcode(String text) {
        Matcher labeled = BARCODE_LABELED.matcher(text);
        if (labeled.find()) {
            return labeled.group(1);
        }
        Matcher bare = BARCODE_BARE.matcher(text);
        return bare.find() ? bare.group(1) : null;
    }

    private static String find(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        String value = matcher.group(1).trim();
        return value.isEmpty() ? null : value;
    }

    /**
     * 尺码解析：支持 39-41 范围展开、逗号/顿号/斜杠分隔、均码、S/M/L 字母码
     */
    static List<String> parseSizes(String sizeText) {
        if (StringUtils.isBlank(sizeText)) {
            return List.of();
        }
        Set<String> sizes = new LinkedHashSet<>();
        String normalized = sizeText.trim().replace('～', '~');
        for (String part : normalized.split("[,，、/]")) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            Matcher range = Pattern.compile("^(\\d{1,3})\\s*[-~]\\s*(\\d{1,3})$").matcher(token);
            if (range.matches()) {
                int from = Integer.parseInt(range.group(1));
                int to = Integer.parseInt(range.group(2));
                if (to >= from && to - from <= 20) {
                    for (int size = from; size <= to; size++) {
                        sizes.add(String.valueOf(size));
                    }
                    continue;
                }
            }
            if (token.length() <= 8) {
                sizes.add(token);
            }
        }
        return new ArrayList<>(sizes);
    }

    private static BigDecimal findPrice(String text) {
        String labeled = find(PRICE_LABELED, text);
        String value = labeled != null ? labeled : find(PRICE_BARE, text);
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

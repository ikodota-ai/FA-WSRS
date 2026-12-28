package org.dromara.fawrs.sales.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 解析 Excel 中粘贴的溯源码纯值或领奖 URL。
 */
public final class MallSaleCodeParser {

    private MallSaleCodeParser() {
    }

    public static ParsedCode parse(String rawValue) {
        if (StringUtils.isBlank(rawValue)) {
            throw new ServiceException("溯源码不能为空");
        }
        String raw = rawValue.trim();
        if (!looksLikeUrl(raw)) {
            return new ParsedCode(raw, null);
        }
        try {
            URI uri = URI.create(raw);
            Map<String, String> parameters = parseQuery(uri.getRawQuery());
            String value = parameters.get("c");
            if (StringUtils.isBlank(value)) {
                throw new ServiceException("溯源链接缺少 c 参数");
            }
            return new ParsedCode(value, StringUtils.trimToNull(parameters.get("s")));
        } catch (IllegalArgumentException exception) {
            throw new ServiceException("溯源链接格式不正确");
        }
    }

    private static boolean looksLikeUrl(String raw) {
        return raw.startsWith("https://") || raw.startsWith("http://");
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> result = new HashMap<>();
        if (StringUtils.isBlank(rawQuery)) {
            return result;
        }
        for (String pair : rawQuery.split("&")) {
            int separator = pair.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            String key = decode(pair.substring(0, separator));
            String value = decode(pair.substring(separator + 1));
            result.put(key, value);
        }
        return result;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    public record ParsedCode(String value, String sign) {
    }
}

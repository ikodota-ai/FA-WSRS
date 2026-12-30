package org.dromara.fawrs.sales.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.springframework.stereotype.Component;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class WarehouseCodeInputParser {

    public Parsed parse(String content) {
        String raw = StringUtils.trim(content);
        if (StringUtils.isBlank(raw)) {
            throw new ServiceException("扫码内容不能为空");
        }
        boolean link = looksStructured(raw);
        if (!link) {
            return new Parsed(raw, null, raw);
        }

        int question = raw.indexOf('?');
        String query = question >= 0 ? raw.substring(question + 1) : raw;
        int fragment = query.indexOf('#');
        if (fragment >= 0) {
            query = query.substring(0, fragment);
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int equals = pair.indexOf('=');
            String name = equals > 0 ? pair.substring(0, equals) : pair;
            String value = equals > 0 ? pair.substring(equals + 1) : "";
            params.put(name, decode(value));
        }
        String uniqueValue = StringUtils.trimToNull(params.get("c"));
        String sign = StringUtils.trimToNull(params.get("s"));
        if (uniqueValue == null || sign == null) {
            throw new ServiceException("溯源码链接参数不完整");
        }
        return new Parsed(uniqueValue, sign, raw);
    }

    private boolean looksStructured(String raw) {
        return raw.startsWith("http://") || raw.startsWith("https://")
            || raw.contains("?") || raw.startsWith("c=") || raw.startsWith("s=");
    }

    private String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8.name());
        } catch (Exception exception) {
            throw new ServiceException("溯源码链接编码无效");
        }
    }

    public record Parsed(String uniqueValue, String sign, String raw) {
    }
}

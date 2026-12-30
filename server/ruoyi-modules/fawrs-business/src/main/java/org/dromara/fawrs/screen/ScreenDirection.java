package org.dromara.fawrs.screen;

import org.dromara.common.core.exception.ServiceException;

import java.util.Locale;

public enum ScreenDirection {
    ALL, SALE, RETURN, IMPORT;

    public static ScreenDirection normalize(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) {
            value = "ALL";
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("不支持的大屏事件方向：" + raw);
        }
    }
}

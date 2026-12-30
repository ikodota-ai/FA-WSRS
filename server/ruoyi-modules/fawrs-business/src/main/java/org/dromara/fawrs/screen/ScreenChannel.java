package org.dromara.fawrs.screen;

import org.dromara.common.core.exception.ServiceException;

import java.util.List;
import java.util.Locale;

public enum ScreenChannel {
    ALL(List.of("STORE", "WAREHOUSE", "MALL")),
    STORE(List.of("STORE")),
    WAREHOUSE(List.of("WAREHOUSE")),
    MALL(List.of("MALL"));

    private final List<String> saleChannels;

    ScreenChannel(List<String> saleChannels) {
        this.saleChannels = saleChannels;
    }

    public List<String> saleChannels() {
        return saleChannels;
    }

    public static ScreenChannel normalize(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (value.isEmpty()) {
            value = "ALL";
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("不支持的大屏销售渠道：" + raw);
        }
    }
}

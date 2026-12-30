package org.dromara.fawrs.notify.service;

import org.dromara.common.core.utils.DesensitizedUtils;
import org.dromara.common.core.utils.StringUtils;

public final class NotifySensitive {

    private NotifySensitive() {
    }

    public static String maskOpenid(String openid) {
        if (StringUtils.isBlank(openid)) {
            return openid;
        }
        return DesensitizedUtils.maskHighSecurity(openid.trim(), 4, 4);
    }

    public static boolean isMasked(String value) {
        return StringUtils.isNotBlank(value) && value.indexOf('*') >= 0;
    }
}

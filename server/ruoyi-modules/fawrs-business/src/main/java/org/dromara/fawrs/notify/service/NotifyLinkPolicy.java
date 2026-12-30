package org.dromara.fawrs.notify.service;

import org.dromara.common.core.utils.StringUtils;

import java.util.regex.Pattern;

public final class NotifyLinkPolicy {

    private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:.*");

    private NotifyLinkPolicy() {
    }

    public static String sanitize(String link) {
        if (StringUtils.isBlank(link)) {
            return null;
        }
        String value = link.trim();
        if (value.indexOf('\\') >= 0 || startsWithControlCharacter(value) || SCHEME.matcher(value).matches()) {
            return null;
        }
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        if (value.startsWith("//")) {
            return null;
        }
        return value;
    }

    private static boolean startsWithControlCharacter(String value) {
        return value.codePoints().anyMatch(Character::isISOControl);
    }
}

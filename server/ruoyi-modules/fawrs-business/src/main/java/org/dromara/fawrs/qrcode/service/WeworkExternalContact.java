package org.dromara.fawrs.qrcode.service;

import java.util.Set;

public record WeworkExternalContact(String externalUserid, String unionid,
                                    Set<String> followUserIds) {
}

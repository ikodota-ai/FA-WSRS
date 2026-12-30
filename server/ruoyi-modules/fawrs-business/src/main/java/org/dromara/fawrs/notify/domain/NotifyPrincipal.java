package org.dromara.fawrs.notify.domain;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;

import java.util.Set;

public record NotifyPrincipal(String tenantId, String type, Long id, String name) {

    public static final String SYS_USER = "SYS_USER";
    public static final String SALESPERSON = "SALESPERSON";
    public static final String STORE = "STORE";
    public static final String MERCHANT = "MERCHANT";

    private static final Set<String> TYPES = Set.of(SYS_USER, SALESPERSON, STORE, MERCHANT);

    public NotifyPrincipal {
        if (StringUtils.isBlank(tenantId)) {
            throw new ServiceException("通知主体租户不能为空");
        }
        if (!TYPES.contains(type)) {
            throw new ServiceException("不支持的通知主体类型");
        }
        if (id == null || id <= 0) {
            throw new ServiceException("通知主体 ID 不合法");
        }
    }
}

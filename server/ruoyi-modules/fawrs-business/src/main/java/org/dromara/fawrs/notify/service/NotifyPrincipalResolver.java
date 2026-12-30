package org.dromara.fawrs.notify.service;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;

public final class NotifyPrincipalResolver {

    private NotifyPrincipalResolver() {
    }

    public static NotifyPrincipal fromStore(StoreLoginUser user) {
        if (user == null) {
            throw new ServiceException("登录状态无效", 401);
        }
        return switch (user.getIdentity()) {
            case StoreIdentities.EMPLOYEE -> sysUser(user);
            case StoreIdentities.STAFF -> new NotifyPrincipal(user.getTenantId(),
                NotifyPrincipal.SALESPERSON, user.getSalespersonId(), user.getDisplayName());
            case StoreIdentities.STORE -> new NotifyPrincipal(user.getTenantId(),
                NotifyPrincipal.STORE, user.getStoreId(), user.getDisplayName());
            case StoreIdentities.MERCHANT -> new NotifyPrincipal(user.getTenantId(),
                NotifyPrincipal.MERCHANT, user.getMerchantId(), user.getDisplayName());
            default -> throw new ServiceException("当前身份不支持通知收件箱", 403);
        };
    }

    private static NotifyPrincipal sysUser(StoreLoginUser user) {
        return new NotifyPrincipal(user.getTenantId(), NotifyPrincipal.SYS_USER,
            user.getUserId(), user.getDisplayName());
    }
}

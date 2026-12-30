package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.service.NotifyPrincipalResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("dev")
class NotifyPrincipalResolverTest {

    @Test
    void mapsEveryStoreIdentityToItsOwnPrincipal() {
        assertEquals(NotifyPrincipal.SYS_USER,
            NotifyPrincipalResolver.fromStore(user(StoreIdentities.EMPLOYEE, 11L)).type());
        assertEquals(NotifyPrincipal.SALESPERSON,
            NotifyPrincipalResolver.fromStore(user(StoreIdentities.STAFF, 12L)).type());
        assertEquals(NotifyPrincipal.STORE,
            NotifyPrincipalResolver.fromStore(user(StoreIdentities.STORE, 13L)).type());
        assertEquals(NotifyPrincipal.MERCHANT,
            NotifyPrincipalResolver.fromStore(user(StoreIdentities.MERCHANT, 14L)).type());
    }

    @Test
    void rejectsStaffLoginWithoutSalespersonBinding() {
        StoreLoginUser user = user(StoreIdentities.STAFF, 12L);
        user.setSalespersonId(null);
        assertThrows(ServiceException.class, () -> NotifyPrincipalResolver.fromStore(user));
    }

    private StoreLoginUser user(String identity, Long id) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setUserId(id);
        user.setIdentity(identity);
        user.setSalespersonId(12L);
        user.setStoreId(13L);
        user.setMerchantId(14L);
        user.setDisplayName("测试用户");
        return user;
    }
}

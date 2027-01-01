package org.dromara.fawrs.notify;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.notify.service.NotifySubjectService;
import org.dromara.fawrs.notify.service.NotifySubjectService.ManagedNotifySubject;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class NotifySubjectServiceTest {

    @Mock private StoreMapper storeMapper;
    private NotifySubjectService service;

    @BeforeEach
    void setUp() {
        service = new NotifySubjectService(storeMapper);
    }

    @Test
    void merchantCanManageOwnMerchant() {
        ManagedNotifySubject subject = service.resolve(merchantUser(33L), null);

        assertEquals(NotifyOwnerScope.MERCHANT, subject.ownerScope());
        assertEquals(33L, subject.ownerId());
        assertEquals(NotifyPrincipal.MERCHANT, subject.principalType());
        assertEquals(33L, subject.principalId());
    }

    @Test
    void merchantCanManageOwnStore() {
        when(storeMapper.selectOne(any())).thenReturn(store(12L, 33L, "100001"));

        ManagedNotifySubject subject = service.resolve(merchantUser(33L), 12L);

        assertEquals(NotifyOwnerScope.STORE, subject.ownerScope());
        assertEquals(12L, subject.ownerId());
        assertEquals(NotifyPrincipal.STORE, subject.principalType());
        assertEquals(12L, subject.principalId());
        assertEquals(12L, subject.selectedStoreId());
    }

    @Test
    void merchantCannotManageAnotherMerchantsStore() {
        when(storeMapper.selectOne(any())).thenReturn(store(12L, 99L, "100001"));

        assertThrows(ServiceException.class,
            () -> service.resolve(merchantUser(33L), 12L));
    }

    @Test
    void storeCannotSwitchToAnotherStore() {
        assertThrows(ServiceException.class,
            () -> service.resolve(storeUser(12L), 13L));
    }

    @Test
    void staffCannotSubmitStoreOrSalespersonId() {
        StoreLoginUser user = staffUser(88L, 12L);

        assertThrows(ServiceException.class, () -> service.resolve(user, 12L));

        ManagedNotifySubject self = service.resolve(user, null);
        assertEquals(NotifyOwnerScope.SELF, self.ownerScope());
        assertEquals(NotifyPrincipal.SALESPERSON, self.principalType());
        assertEquals(88L, self.principalId());
    }

    @Test
    void employeeCanOnlyManageSelf() {
        StoreLoginUser user = employeeUser(108L);

        assertThrows(ServiceException.class, () -> service.resolve(user, 12L));

        ManagedNotifySubject self = service.resolve(user, null);
        assertEquals(NotifyOwnerScope.SELF, self.ownerScope());
        assertEquals(NotifyPrincipal.SYS_USER, self.principalType());
        assertEquals(108L, self.principalId());
    }

    @Test
    void merchantStoreOptionsAreScopedToItself() {
        when(storeMapper.selectList(any())).thenReturn(List.of(store(12L, 33L, "100001")));

        List<NotifySubjectService.StoreOption> stores = service.manageableStores(merchantUser(33L));

        assertEquals(1, stores.size());
        assertEquals(12L, stores.get(0).id());
    }

    private StoreLoginUser merchantUser(Long merchantId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.MERCHANT);
        user.setMerchantId(merchantId);
        user.setDisplayName("测试商家");
        return user;
    }

    private StoreLoginUser storeUser(Long storeId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STORE);
        user.setStoreId(storeId);
        user.setStoreCode("S00001");
        user.setStoreName("测试门店");
        return user;
    }

    private StoreLoginUser staffUser(Long salespersonId, Long storeId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STAFF);
        user.setSalespersonId(salespersonId);
        user.setStoreId(storeId);
        user.setDisplayName("测试店员");
        return user;
    }

    private StoreLoginUser employeeUser(Long userId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.EMPLOYEE);
        user.setUserId(userId);
        user.setDisplayName("测试员工");
        return user;
    }

    private Store store(Long id, Long merchantId, String tenantId) {
        Store store = new Store();
        store.setId(id);
        store.setMerchantId(merchantId);
        store.setTenantId(tenantId);
        store.setCode("S" + id);
        store.setName("测试门店" + id);
        store.setOrgType(Store.ORG_STORE);
        store.setStatus("0");
        return store;
    }
}

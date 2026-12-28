package org.dromara.fawrs.org.service;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SalespersonWecomServiceTest {

    private static final String TENANT = "952446";
    private static final Long STORE_ID = 10L;
    private static final Long MERCHANT_ID = 20L;

    @Mock
    private SalespersonMapper salespersonMapper;
    @Mock
    private StoreMapper storeMapper;
    @Mock
    private MerchantMapper merchantMapper;
    @Mock
    private WecomTenantLock tenantLock;

    private SalespersonWecomService service;

    @BeforeEach
    void setUp() {
        service = new SalespersonWecomService(salespersonMapper, storeMapper, merchantMapper, tenantLock);
        lenient().when(tenantLock.runLocked(anyString(), any())).thenAnswer(invocation ->
            ((Supplier<?>) invocation.getArgument(1)).get());
    }

    @Test
    void rejectsUseridOccupiedByAnotherSalespersonAndReportsVisibleLocation() {
        Salesperson current = staff(1L, "old", "https://old-qr");
        Salesperson occupier = staff(2L, "zhangsan", null);
        when(salespersonMapper.selectById(1L)).thenReturn(current);
        when(salespersonMapper.selectOne(any())).thenReturn(occupier);
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        Merchant merchant = new Merchant();
        merchant.setId(MERCHANT_ID);
        merchant.setName("测试商家");
        when(merchantMapper.selectById(MERCHANT_ID)).thenReturn(merchant);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.bindUserid(TENANT, 1L, STORE_ID, "zhangsan", UserScope.unrestricted()));

        assertTrue(error.getMessage().contains("已绑定其他店员"));
        assertTrue(error.getMessage().contains("测试商家"));
        assertTrue(error.getMessage().contains("测试门店"));
        assertTrue(error.getMessage().contains("店员2"));
        verify(salespersonMapper, never()).update(any(), any());
    }

    @Test
    void hidesOccupierLocationOutsideCurrentDataScope() {
        Salesperson current = staff(1L, "old", null);
        Salesperson occupier = staff(2L, "zhangsan", null);
        when(salespersonMapper.selectById(1L)).thenReturn(current);
        when(salespersonMapper.selectOne(any())).thenReturn(occupier);
        when(storeMapper.selectById(STORE_ID)).thenReturn(store());
        UserScope limited = UserScope.of(Set.of(), Set.of(999L), Set.of(88L));

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.bindUserid(TENANT, 1L, STORE_ID, "zhangsan", limited));

        assertTrue(error.getMessage().contains("请先解绑"));
        assertTrue(!error.getMessage().contains("测试门店"));
        verify(merchantMapper, never()).selectById(any());
    }

    @Test
    void rebindingClearsOldQrWithNullAwareUpdateWrapper() {
        Salesperson current = staff(1L, "old", "https://old-qr");
        when(salespersonMapper.selectById(1L)).thenReturn(current);
        when(salespersonMapper.selectOne(any())).thenReturn(null);

        service.bindUserid(TENANT, 1L, STORE_ID, "new", UserScope.unrestricted());

        UpdateWrapper<Salesperson> wrapper = captureUpdate();
        assertTrue(wrapper.getSqlSet().contains("wecom_userid="));
    assertTrue(wrapper.getSqlSet().contains("wecom_qr_url="), wrapper.getSqlSet());
    assertTrue(wrapper.getParamNameValuePairs().containsValue(null),
        wrapper.getParamNameValuePairs().toString());
        assertTrue(wrapper.getParamNameValuePairs().containsValue("new"));
    }

    @Test
    void bindingSameUseridKeepsExistingQr() {
        Salesperson current = staff(1L, "zhangsan", "https://old-qr");
        when(salespersonMapper.selectById(1L)).thenReturn(current);

        service.bindUserid(TENANT, 1L, STORE_ID, "zhangsan", UserScope.unrestricted());

        UpdateWrapper<Salesperson> wrapper = captureUpdate();
        assertTrue(wrapper.getParamNameValuePairs().containsValue("https://old-qr"));
        verify(salespersonMapper, never()).selectOne(any());
    }

    @Test
    void manualProfileClearsSubmittedOldQrWhenUseridChanges() {
        Salesperson current = staff(1L, "old", "https://old-qr");
        when(salespersonMapper.selectById(1L)).thenReturn(current);
        when(salespersonMapper.selectOne(any())).thenReturn(null);

        service.updateManualProfile(TENANT, 1L, STORE_ID, "new", "https://old-qr",
            UserScope.unrestricted());

        UpdateWrapper<Salesperson> wrapper = captureUpdate();
        assertTrue(wrapper.getSqlSet().contains("wecom_qr_url="));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(null),
            wrapper.getParamNameValuePairs().toString());
    }

    @Test
    void manualProfileKeepsNewQrWhenUseridChanges() {
        Salesperson current = staff(1L, "old", "https://old-qr");
        when(salespersonMapper.selectById(1L)).thenReturn(current);
        when(salespersonMapper.selectOne(any())).thenReturn(null);

        service.updateManualProfile(TENANT, 1L, STORE_ID, "new", "https://new-qr",
            UserScope.unrestricted());

        UpdateWrapper<Salesperson> wrapper = captureUpdate();
        assertTrue(wrapper.getSqlSet().contains("wecom_qr_url="));
        assertTrue(wrapper.getParamNameValuePairs().containsValue("https://new-qr"));
    }

    @Test
    void unbindClearsUseridAndQr() {
        Salesperson current = staff(1L, "zhangsan", "https://old-qr");
        when(salespersonMapper.selectById(1L)).thenReturn(current);

        assertDoesNotThrow(() -> service.bindUserid(
            TENANT, 1L, STORE_ID, " ", UserScope.unrestricted()));

        UpdateWrapper<Salesperson> wrapper = captureUpdate();
        assertTrue(wrapper.getSqlSet().contains("wecom_userid="));
        assertTrue(wrapper.getSqlSet().contains("wecom_qr_url="));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(null));
    }

    @Test
    void rejectsStaffFromAnotherStoreOrTenantBeforeSaving() {
        Salesperson otherStore = staff(1L, null, null);
        otherStore.setStoreId(11L);
        when(salespersonMapper.selectById(1L)).thenReturn(otherStore);

        assertThrows(ServiceException.class, () -> service.bindUserid(
            TENANT, 1L, STORE_ID, "zhangsan", UserScope.unrestricted()));

        Salesperson otherTenant = staff(1L, null, null);
        otherTenant.setTenantId("other");
        when(salespersonMapper.selectById(1L)).thenReturn(otherTenant);
        assertThrows(ServiceException.class, () -> service.bindUserid(
            TENANT, 1L, STORE_ID, "zhangsan", UserScope.unrestricted()));
        verify(salespersonMapper, never()).update(any(), any());
    }

    private UpdateWrapper<Salesperson> captureUpdate() {
        ArgumentCaptor<UpdateWrapper<Salesperson>> captor = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(salespersonMapper).update(isNull(), captor.capture());
        return captor.getValue();
    }

    private Salesperson staff(Long id, String userid, String qrUrl) {
        Salesperson staff = new Salesperson();
        staff.setId(id);
        staff.setTenantId(TENANT);
        staff.setStoreId(STORE_ID);
        staff.setName("店员" + id);
        staff.setWecomUserid(userid);
        staff.setWecomQrUrl(qrUrl);
        return staff;
    }

    private Store store() {
        Store store = new Store();
        store.setId(STORE_ID);
        store.setTenantId(TENANT);
        store.setMerchantId(MERCHANT_ID);
        store.setName("测试门店");
        return store;
    }
}

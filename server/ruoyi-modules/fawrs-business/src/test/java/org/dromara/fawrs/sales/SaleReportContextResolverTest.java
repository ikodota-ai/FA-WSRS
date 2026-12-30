package org.dromara.fawrs.sales;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.sales.service.SaleReportContext;
import org.dromara.fawrs.sales.service.SaleReportContextResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SaleReportContextResolverTest {

    private static final String TENANT = "100001";

    @Mock
    private StoreMapper storeMapper;
    @Mock
    private SalespersonMapper salespersonMapper;
    @Mock
    private WarehouseAccessService warehouseAccess;

    private SaleReportContextResolver resolver;
    private Store store;

    @BeforeEach
    void setUp() {
        resolver = new SaleReportContextResolver(storeMapper, salespersonMapper, warehouseAccess);
        store = new Store();
        store.setId(10L);
        store.setTenantId(TENANT);
        store.setMerchantId(20L);
        store.setStatus("0");
        store.setAccountSalespersonId(12L);
        lenient().when(storeMapper.selectById(10L)).thenReturn(store);
    }

    @Test
    void staffAlwaysOwnsSaleRegardlessOfClientSelection() {
        Salesperson self = activeStaff(11L);
        when(salespersonMapper.selectById(11L)).thenReturn(self);
        StoreLoginUser user = user(StoreIdentities.STAFF, 11L);

        SaleReportContext context = resolver.resolve(user, 999L, 13L);

        assertEquals(10L, context.store().getId());
        assertEquals(11L, context.claimOwner().getId());
        assertEquals("SELF", context.ownerSource());
    }

    @Test
    void storeUsesExplicitOwnerBeforeAccountDefault() {
        Salesperson selected = activeStaff(13L);
        when(salespersonMapper.selectById(13L)).thenReturn(selected);

        SaleReportContext context = resolver.resolve(
            user(StoreIdentities.STORE, null), null, 13L);

        assertEquals(13L, context.claimOwner().getId());
        assertEquals("SELECTED", context.ownerSource());
    }

    @Test
    void storeFallsBackToAccountDefault() {
        Salesperson defaultOwner = activeStaff(12L);
        when(salespersonMapper.selectById(12L)).thenReturn(defaultOwner);

        SaleReportContext context = resolver.resolve(
            user(StoreIdentities.STORE, null), null, null);

        assertEquals(12L, context.claimOwner().getId());
        assertEquals("STORE_DEFAULT", context.ownerSource());
    }

    @Test
    void merchantMustSelectOwnStoreAndMayLeaveOwnerEmpty() {
        StoreLoginUser merchant = user(StoreIdentities.MERCHANT, null);
        merchant.setStoreId(null);

        assertThrows(ServiceException.class, () -> resolver.resolve(merchant, null, null));

        SaleReportContext context = resolver.resolve(merchant, 10L, null);
        assertEquals(20L, context.store().getMerchantId());
        assertNull(context.claimOwner());
        assertNull(context.ownerSource());
    }

    @Test
    void merchantCannotUseAnotherMerchantsStoreOrOtherStoreStaff() {
        StoreLoginUser merchant = user(StoreIdentities.MERCHANT, null);
        merchant.setMerchantId(21L);
        assertThrows(ServiceException.class, () -> resolver.resolve(merchant, 10L, null));

        merchant.setMerchantId(20L);
        Salesperson otherStore = activeStaff(13L);
        otherStore.setStoreId(11L);
        when(salespersonMapper.selectById(13L)).thenReturn(otherStore);
        assertThrows(ServiceException.class, () -> resolver.resolve(merchant, 10L, 13L));
    }

    @Test
    void adminImportCanSpecifyStoreAndOwnerWithoutMerchantScope() {
        Salesperson selected = activeStaff(13L);
        when(salespersonMapper.selectById(13L)).thenReturn(selected);
        StoreLoginUser admin = user("admin", null);
        admin.setMerchantId(null);
        admin.setStoreId(null);

        SaleReportContext context = resolver.resolve(admin, 10L, 13L);

        assertEquals(10L, context.store().getId());
        assertEquals(13L, context.claimOwner().getId());
        assertEquals("SELECTED", context.ownerSource());
    }

    @Test
    void employeeMustSelectAuthorizedWarehouseAndHasNoClaimOwner() {
        Store warehouse = new Store();
        warehouse.setId(31L);
        warehouse.setTenantId(TENANT);
        warehouse.setOrgType(Store.ORG_WAREHOUSE);
        warehouse.setStatus("0");
        when(storeMapper.selectById(31L)).thenReturn(warehouse);
        when(warehouseAccess.requireWarehouse(org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.eq(31L))).thenReturn(warehouse);
        StoreLoginUser employee = user(StoreIdentities.EMPLOYEE, null);
        employee.setStoreId(null);
        employee.setMerchantId(null);

        SaleReportContext context = resolver.resolve(employee, 31L, 13L);

        assertEquals(31L, context.store().getId());
        assertNull(context.claimOwner());
        assertNull(context.ownerSource());
    }

    private Salesperson activeStaff(Long id) {
        Salesperson staff = new Salesperson();
        staff.setId(id);
        staff.setTenantId(TENANT);
        staff.setStoreId(10L);
        staff.setStatus("0");
        return staff;
    }

    private StoreLoginUser user(String identity, Long salespersonId) {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId(TENANT);
        user.setIdentity(identity);
        user.setMerchantId(20L);
        user.setStoreId(10L);
        user.setSalespersonId(salespersonId);
        return user;
    }
}

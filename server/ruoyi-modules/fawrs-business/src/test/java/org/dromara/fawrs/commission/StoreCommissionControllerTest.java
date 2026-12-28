package org.dromara.fawrs.commission;

import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.commission.controller.StoreCommissionController;
import org.dromara.fawrs.commission.dto.StaffCommissionBalance;
import org.dromara.fawrs.commission.service.CommissionQueryService;
import org.dromara.fawrs.commission.service.CommissionSettlementService;
import org.dromara.fawrs.commission.service.StaffReceiveBindingService;
import org.dromara.fawrs.identity.FawrsLoginHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
@ExtendWith(MockitoExtension.class)
class StoreCommissionControllerTest {

    @Mock private CommissionSettlementService settlementService;
    @Mock private CommissionQueryService queryService;
    @Mock private StaffReceiveBindingService bindingService;

    @Test
    void summaryAlwaysUsesSalespersonIdFromLoginSession() {
        StoreCommissionController controller = new StoreCommissionController(
            settlementService, queryService, bindingService);
        StoreLoginUser user = staff();
        StaffCommissionBalance expected = new StaffCommissionBalance(100, 200, 0, 0, 0, 0, 200);
        when(settlementService.balance("100001", 55L)).thenReturn(expected);

        try (MockedStatic<FawrsLoginHelper> helper = mockStatic(FawrsLoginHelper.class)) {
            helper.when(() -> FawrsLoginHelper.requireIdentity(StoreIdentities.STAFF)).thenReturn(user);

            StaffCommissionBalance result = controller.summary().getData();

            assertEquals(expected, result);
            verify(settlementService).balance("100001", 55L);
        }
    }

    @Test
    void merchantCannotReadStaffCommission() {
        StoreCommissionController controller = new StoreCommissionController(
            settlementService, queryService, bindingService);
        try (MockedStatic<FawrsLoginHelper> helper = mockStatic(FawrsLoginHelper.class)) {
            helper.when(() -> FawrsLoginHelper.requireIdentity(StoreIdentities.STAFF))
                .thenThrow(new ServiceException("当前身份无权执行该操作", 403));

            assertThrows(ServiceException.class, controller::summary);
        }
    }

    private StoreLoginUser staff() {
        StoreLoginUser user = new StoreLoginUser();
        user.setTenantId("100001");
        user.setIdentity(StoreIdentities.STAFF);
        user.setSalespersonId(55L);
        user.setStoreId(72L);
        return user;
    }
}

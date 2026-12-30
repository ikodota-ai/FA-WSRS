package org.dromara.fawrs.sales;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.service.SaleService;
import org.dromara.fawrs.sales.service.WarehouseOrderQueryService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class WarehouseOrderQueryServiceTest {

    @Mock private WarehouseAccessService warehouseAccess;
    @Mock private SaleOrderMapper orderMapper;
    @Mock private SaleService saleService;

    private WarehouseOrderQueryService queryService;
    private StoreLoginUser user;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SaleOrder.class);
    }

    @BeforeEach
    void setUp() {
        queryService = new WarehouseOrderQueryService(warehouseAccess, orderMapper, saleService);
        user = new StoreLoginUser();
        user.setTenantId("952446");
        user.setIdentity(StoreIdentities.EMPLOYEE);
        user.setUserId(901L);
    }

    @Test
    void pageRestrictsToAuthorizedWarehouseChannel() {
        Store warehouse = new Store();
        warehouse.setId(31L);
        when(warehouseAccess.requireWarehouse(user, 31L)).thenReturn(warehouse);
        when(orderMapper.selectPage(any(), any())).thenAnswer(invocation -> {
            Page<SaleOrder> page = invocation.getArgument(0);
            page.setRecords(List.of());
            page.setTotal(0);
            return page;
        });

        queryService.page(user, 31L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 29),
            "submitted", "SO", new PageQuery(10, 1));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<SaleOrder>> captor =
            ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(orderMapper).selectPage(any(), captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertTrue(sql.contains("business_channel"), sql);
        assertTrue(sql.contains("store_id"), sql);
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue("WAREHOUSE"));
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue(31L));
    }

    @Test
    void rejectsUnauthorizedWarehouseBeforeQueryingOrders() {
        when(warehouseAccess.requireWarehouse(user, 32L))
            .thenThrow(new ServiceException("无权操作该仓库", 403));

        assertThrows(ServiceException.class, () -> queryService.page(user, 32L, null, null,
            null, null, new PageQuery(10, 1)));
        verify(orderMapper, never()).selectPage(any(), any());
    }
}

package org.dromara.fawrs.screen;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderItemMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.redisson.api.RedissonClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("dev")
class ScreenServiceTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SaleOrder.class);
        TableInfoHelper.initTableInfo(assistant, Store.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void blankChannelDefaultsToAllAndKeepsUserScopeOnEverySaleQuery() {
        SaleOrderMapper saleOrderMapper = mock(SaleOrderMapper.class);
        SaleOrderItemMapper saleOrderItemMapper = mock(SaleOrderItemMapper.class);
        StoreMapper storeMapper = mock(StoreMapper.class);
        UserScope scope = UserScope.of(Set.of(1L), Set.of(20L), Set.of(1L));
        UserScopeService userScopeService = new UserScopeService(null, null, null, null) {
            @Override
            public UserScope current() {
                return scope;
            }
        };
        ScreenService screenService = new ScreenService(
            saleOrderMapper, saleOrderItemMapper, storeMapper, userScopeService);

        Store store = store(10L, Store.ORG_STORE, "门店");
        Store warehouse = store(20L, Store.ORG_WAREHOUSE, "仓库");
        when(storeMapper.selectList(any())).thenReturn(List.of(store, warehouse));
        when(saleOrderMapper.selectList(any())).thenReturn(List.of());
        when(saleOrderMapper.selectMaps(any())).thenAnswer(invocation -> {
            QueryWrapper<SaleOrder> wrapper = invocation.getArgument(0);
            String select = String.valueOf(wrapper.getSqlSelect());
            if (select.contains("store_id AS storeId")) {
                return List.of(Map.of(
                    "storeId", 20L, "channel", "WAREHOUSE", "orderCount", 1L,
                    "netQty", 4L, "totalAmount", new BigDecimal("88.00")));
            }
            if (select.contains("biz_date AS bizDate") || select.contains("business_channel AS channel")) {
                return List.of();
            }
            return List.of(Map.of("orderCount", 3L, "netQty", 8L,
                "totalAmount", new BigDecimal("12.3")));
        });

        Map<String, Object> result;
        try (MockedStatic<SpringUtil> spring = mockStatic(SpringUtil.class);
             MockedStatic<LoginHelper> login = mockStatic(LoginHelper.class);
             MockedStatic<RedisUtils> redis = mockStatic(RedisUtils.class)) {
            spring.when(() -> SpringUtil.getBean(RedissonClient.class))
                .thenReturn(mock(RedissonClient.class));
            login.when(LoginHelper::getTenantId).thenReturn("000000");
            login.when(LoginHelper::getUserId).thenReturn(99L);
            result = screenService.stats(null);
        }

        Map<String, Object> today = (Map<String, Object>) result.get("today");
        List<Map<String, Object>> trend = (List<Map<String, Object>>) result.get("trend7d");
        List<Map<String, Object>> source = (List<Map<String, Object>>) result.get("sourceAgg");
        List<Map<String, Object>> top = (List<Map<String, Object>>) result.get("storeTop");
        assertAll(
            () -> assertEquals("ALL", result.get("channel")),
            () -> assertEquals(1L, result.get("warehouseCount")),
            () -> assertEquals("12.30", today.get("totalAmount")),
            () -> assertEquals(7, trend.size()),
            () -> assertEquals(3, source.size()),
            () -> assertEquals(20L, top.get(0).get("orgId")),
            () -> assertEquals(Store.ORG_WAREHOUSE, top.get(0).get("orgType")),
            () -> assertEquals("WAREHOUSE", top.get(0).get("channel"))
        );

        ArgumentCaptor<Wrapper<SaleOrder>> mapsCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(saleOrderMapper, atLeastOnce()).selectMaps(mapsCaptor.capture());
        mapsCaptor.getAllValues().forEach(this::assertScopedAllChannelQuery);

        ArgumentCaptor<Wrapper<SaleOrder>> listCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(saleOrderMapper, atLeastOnce()).selectList(listCaptor.capture());
        listCaptor.getAllValues().forEach(this::assertScopedAllChannelQuery);
    }

    private Store store(Long id, String orgType, String name) {
        Store store = new Store();
        store.setId(id);
        store.setMerchantId(1L);
        store.setOrgType(orgType);
        store.setName(name);
        return store;
    }

    private void assertScopedAllChannelQuery(Wrapper<SaleOrder> wrapper) {
        String sql = wrapper.getSqlSegment();
        assertTrue(sql.contains("business_channel IN"), sql);
        assertTrue(sql.contains("merchant_id IN"), sql);
        assertTrue(sql.contains("store_id IN"), sql);
    }
}

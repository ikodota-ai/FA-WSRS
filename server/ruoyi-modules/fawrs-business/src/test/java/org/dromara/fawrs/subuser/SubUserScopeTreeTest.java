package org.dromara.fawrs.subuser;

import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScopeService;
import org.dromara.system.mapper.SysDeptMapper;
import org.dromara.system.mapper.SysRoleMapper;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.mapper.SysUserRoleMapper;
import org.dromara.system.service.ISysUserService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class SubUserScopeTreeTest {

    @Mock private ISysUserService userService;
    @Mock private GlobalAccountService globalAccountService;
    @Mock private SysUserMapper userMapper;
    @Mock private SysRoleMapper roleMapper;
    @Mock private SysDeptMapper deptMapper;
    @Mock private SysUserRoleMapper userRoleMapper;
    @Mock private MerchantMapper merchantMapper;
    @Mock private StoreMapper storeMapper;
    @Mock private UserScopeService userScopeService;
    @InjectMocks private SubUserService subUserService;

    @Test
    void putsWarehousesInSeparateGroupInsteadOfGroupingByNullMerchant() {
        Store store = store(31L, 20L, "STORE");
        Store warehouse = store(32L, null, "WAREHOUSE");
        when(storeMapper.selectList(any())).thenReturn(List.of(store, warehouse));
        Merchant merchant = new Merchant();
        merchant.setId(20L);
        merchant.setName("商家A");
        merchant.setCode("M001");
        when(merchantMapper.selectList(any())).thenReturn(List.of(merchant));

        List<Map<String, Object>> tree = subUserService.scopeTree();

        assertEquals(2, tree.size());
        assertEquals("m20", tree.get(0).get("id"));
        assertEquals(1, ((List<?>) tree.get(0).get("children")).size());
        assertEquals("wgroup", tree.get(1).get("id"));
        List<?> warehouses = (List<?>) tree.get(1).get("children");
        assertEquals(1, warehouses.size());
        assertEquals(32L, ((Map<?, ?>) warehouses.get(0)).get("storeId"));
    }

    private Store store(Long id, Long merchantId, String orgType) {
        Store store = new Store();
        store.setId(id);
        store.setMerchantId(merchantId);
        store.setOrgType(orgType);
        store.setCode("S" + id);
        store.setName("组织" + id);
        return store;
    }
}

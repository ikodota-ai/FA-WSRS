package org.dromara.fawrs.platform;

import org.dromara.system.domain.SysRole;
import org.dromara.system.domain.SysRoleMenu;
import org.dromara.system.mapper.SysRoleMapper;
import org.dromara.system.mapper.SysRoleMenuMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class TenantDefaultRoleServiceWarehouseTest {

    @Mock
    private SysRoleMapper roleMapper;
    @Mock
    private SysRoleMenuMapper roleMenuMapper;

    @Test
    void createsWarehouseRoleWithOnlyWarehouseMobilePermissions() {
        when(roleMapper.selectCount(any())).thenReturn(0L);
        TenantDefaultRoleService service = new TenantDefaultRoleService(roleMapper, roleMenuMapper);

        service.seedDefaults("952446");

        ArgumentCaptor<SysRole> roleCaptor = ArgumentCaptor.forClass(SysRole.class);
        verify(roleMapper, org.mockito.Mockito.times(4)).insert(roleCaptor.capture());
        SysRole warehouse = roleCaptor.getAllValues().stream()
            .filter(role -> "warehouse".equals(role.getRoleKey()))
            .findFirst().orElseThrow();
        assertEquals("仓管", warehouse.getRoleName());
        assertEquals("5", warehouse.getDataScope());

        ArgumentCaptor<SysRoleMenu> menuCaptor = ArgumentCaptor.forClass(SysRoleMenu.class);
        verify(roleMenuMapper, org.mockito.Mockito.atLeastOnce()).insert(menuCaptor.capture());
        List<Long> warehouseMenuIds = menuCaptor.getAllValues().stream()
            .filter(menu -> warehouse.getRoleId().equals(menu.getRoleId()))
            .map(SysRoleMenu::getMenuId).toList();
        assertEquals(6, warehouseMenuIds.size());
        assertTrue(warehouseMenuIds.containsAll(List.of(
            9000L, 9017L, 901703L, 901704L, 9018L, 901804L)));

        SysRole operations = roleCaptor.getAllValues().stream()
            .filter(role -> "ops".equals(role.getRoleKey()))
            .findFirst().orElseThrow();
        List<Long> operationsMenuIds = menuCaptor.getAllValues().stream()
            .filter(menu -> operations.getRoleId().equals(menu.getRoleId()))
            .map(SysRoleMenu::getMenuId).toList();
        assertTrue(operationsMenuIds.contains(901103L));
    }
}

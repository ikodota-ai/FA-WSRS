package org.dromara.fawrs.platform;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.system.domain.SysRole;
import org.dromara.system.domain.SysRoleMenu;
import org.dromara.system.mapper.SysRoleMapper;
import org.dromara.system.mapper.SysRoleMenuMapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 开户默认角色（V24）：新企业除管理员外自动带 运营/财务/代管 三个角色，子账号页直接可选
 * 角色定功能（菜单），数据范围在子账号页按商家勾选；代管账号 data_scope=2 强制选范围
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantDefaultRoleService {

    /** 角色定义：key → [名称, data_scope, sort, 菜单ids] */
    private static final Map<String, Object[]> DEFAULT_ROLES = Map.ofEntries(
        Map.entry("ops", new Object[]{"运营管理", "1", 2, List.of(9000L, 9001L, 9002L, 9003L, 9004L, 9005L, 9006L, 900601L, 9007L, 9008L, 9011L, 901101L, 901103L, 9013L, 901301L, 901302L, 9017L, 901701L, 901702L, 901703L, 901704L, 9018L, 901801L, 901802L, 901803L, 901804L, 9019L)}),
        Map.entry("finance", new Object[]{"财务管理", "1", 3, List.of(9000L, 9009L)}),
        Map.entry("agent", new Object[]{"代管账号", "2", 4, List.of(9000L, 9001L, 9005L, 9008L)}),
        Map.entry("warehouse", new Object[]{"仓管", "5", 5, List.of(9000L, 9017L, 901703L, 901704L, 9018L, 901804L)})
    );

    private final SysRoleMapper sysRoleMapper;
    private final SysRoleMenuMapper sysRoleMenuMapper;

    /**
     * 为新租户补建默认角色（已有同 key 角色则跳过，幂等）
     */
    public void seedDefaults(String tenantId) {
        TenantHelper.ignore(() -> {
            for (Map.Entry<String, Object[]> entry : DEFAULT_ROLES.entrySet()) {
                String roleKey = entry.getKey();
                Object[] def = entry.getValue();
                Long exists = sysRoleMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysRole>()
                    .eq(SysRole::getTenantId, tenantId).eq(SysRole::getRoleKey, roleKey).eq(SysRole::getDelFlag, "0"));
                if (exists != null && exists > 0) {
                    continue;
                }
                SysRole role = new SysRole();
                role.setRoleId(IdWorker.getId());
                role.setTenantId(tenantId);
                role.setRoleName((String) def[0]);
                role.setRoleKey(roleKey);
                role.setRoleSort((Integer) def[2]);
                role.setDataScope((String) def[1]);
                role.setMenuCheckStrictly(true);
                role.setDeptCheckStrictly(true);
                role.setStatus("0");
                role.setRemark("开户默认角色（V24/V41）");
                role.setCreateBy(1L);
                sysRoleMapper.insert(role);
                @SuppressWarnings("unchecked")
                List<Long> menuIds = (List<Long>) def[3];
                for (Long menuId : menuIds) {
                    SysRoleMenu roleMenu = new SysRoleMenu();
                    roleMenu.setRoleId(role.getRoleId());
                    roleMenu.setMenuId(menuId);
                    sysRoleMenuMapper.insert(roleMenu);
                }
            }
        });
        log.info("[PLATFORM] 默认角色补建完成 tenant={}", tenantId);
    }
}

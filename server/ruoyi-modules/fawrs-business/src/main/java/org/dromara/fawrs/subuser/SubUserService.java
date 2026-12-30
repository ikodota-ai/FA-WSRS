package org.dromara.fawrs.subuser;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.constant.TenantConstants;
import org.dromara.common.core.enums.UserType;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScopeService;
import org.dromara.system.domain.SysDept;
import org.dromara.system.domain.SysRole;
import org.dromara.system.domain.SysUser;
import org.dromara.system.domain.SysUserRole;
import org.dromara.system.domain.bo.SysUserBo;
import org.dromara.system.domain.vo.SysRoleVo;
import org.dromara.system.mapper.SysDeptMapper;
import org.dromara.system.mapper.SysRoleMapper;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.mapper.SysUserRoleMapper;
import org.dromara.system.service.ISysUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 子账号管理（企业业务-子账号管理）
 * 建人复用框架 SysUserService（挂企业默认部门）+ 角色绑定 + 用户级商家/门店数据范围
 * 规则：roleIds ⊆ 本企业角色；拥有 admin 角色的用户受保护（不可在此停用/删除/改角色）；
 * 空数据范围=什么都看不到（「全部」由角色 data_scope=1 决定，不在此设置）
 */
@Service
@RequiredArgsConstructor
public class SubUserService {

    private final ISysUserService userService;
    private final GlobalAccountService globalAccountService;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final MerchantMapper merchantMapper;
    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    /**
     * 子账号分页（含角色名/范围摘要/保护标记）
     */
    public TableDataInfo<Map<String, Object>> page(String keyword, String status, PageQuery pageQuery) {
        Page<SysUser> page = userMapper.selectPage(pageQuery.build(), new LambdaQueryWrapper<SysUser>()
            .and(StringUtils.isNotBlank(keyword), w -> w.like(SysUser::getUserName, keyword)
                .or().like(SysUser::getNickName, keyword))
            .eq(StringUtils.isNotBlank(status), SysUser::getStatus, status)
            .orderByAsc(SysUser::getUserId));
        List<Map<String, Object>> rows = page.getRecords().stream().map(this::assembleRow).toList();
        TableDataInfo<Map<String, Object>> result = new TableDataInfo<>();
        result.setTotal(page.getTotal());
        result.setRows(rows);
        return result;
    }

    /**
     * 详情（编辑回显：基本信息 + roleIds + merchantIds + storeIds）
     */
    public Map<String, Object> detail(Long userId) {
        SysUser user = requireUser(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userId", user.getUserId());
        result.put("userName", user.getUserName());
        result.put("nickName", user.getNickName());
        result.put("phonenumber", user.getPhonenumber());
        result.put("status", user.getStatus());
        result.put("remark", user.getRemark());
        result.put("roleIds", roleIdsOf(userId));
        result.put("merchantIds", userScopeService.of(userId).merchantIds());
        result.put("storeIds", userScopeService.of(userId).storeIds());
        result.put("adminRole", hasAdminRole(userId));
        return result;
    }

    /**
     * 创建子账号（用户 + 角色 + 数据范围，同事务）
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(String userName, String nickName, String rawPassword, String phonenumber,
                       String remark, Collection<Long> roleIds, Collection<Long> merchantIds, Collection<Long> storeIds) {
        if (StringUtils.isBlank(userName) || StringUtils.isBlank(nickName) || StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("登录账号/姓名/初始密码不能为空");
        }
        if (roleIds == null || roleIds.isEmpty()) {
            throw new ServiceException("必须选择一个角色（功能权限）");
        }
        String fullUsername = globalAccountService.tenantUsername(userName, LoginHelper.getTenantId());
        SysUserBo bo = new SysUserBo();
        bo.setUserName(fullUsername);
        // M15：账号全局唯一（免选公司登录前提），替代框架租户内唯一
        globalAccountService.assertUsernameGloballyFree(fullUsername);
        validateRoles(roleIds);
        validateScopeTargets(merchantIds, storeIds);

        bo.setNickName(nickName);
        bo.setPhonenumber(phonenumber);
        bo.setRemark(remark);
        bo.setPassword(BCrypt.hashpw(rawPassword));
        bo.setDeptId(defaultDeptId());
        bo.setRoleIds(roleIds.toArray(new Long[0]));
        bo.setUserType(UserType.SYS_USER.getUserType());
        bo.setStatus("0");
        userService.insertUser(bo);
        userScopeService.replaceScopes(bo.getUserId(), merchantIds, storeIds);
        return bo.getUserId();
    }

    /**
     * 编辑（基本信息 + 角色 + 数据范围；admin 角色用户不可改角色/范围）
     */
    @Transactional(rollbackFor = Exception.class)
    public void edit(Long userId, String nickName, String phonenumber, String remark,
                     Collection<Long> roleIds, Collection<Long> merchantIds, Collection<Long> storeIds) {
        SysUser user = requireUser(userId);
        boolean adminRole = hasAdminRole(userId);
        if (adminRole && roleIds != null) {
            throw new ServiceException("企业主管理员的角色不可在此修改");
        }
        if (roleIds != null) {
            if (roleIds.isEmpty()) {
                throw new ServiceException("必须选择一个角色（功能权限）");
            }
            validateRoles(roleIds);
        }
        validateScopeTargets(merchantIds, storeIds);

        SysUser update = new SysUser();
        update.setUserId(user.getUserId());
        update.setNickName(StringUtils.isBlank(nickName) ? user.getNickName() : nickName);
        update.setPhonenumber(phonenumber);
        update.setRemark(remark);
        update.setUpdateTime(new java.util.Date());
        userMapper.updateById(update);
        if (roleIds != null) {
            rebindRoles(userId, roleIds);
        }
        if (!adminRole) {
            userScopeService.replaceScopes(userId, merchantIds, storeIds);
        }
    }

    /**
     * 停用/恢复（admin 角色用户受保护）
     */
    public void changeStatus(Long userId, String status) {
        if (!StringUtils.equalsAny(status, "0", "1")) {
            throw new ServiceException("状态值不正确");
        }
        requireUser(userId);
        checkNotAdmin(userId, "企业主管理员不可停用");
        userService.updateUserStatus(userId, status);
    }

    /**
     * 重置密码
     */
    public void resetPassword(Long userId, String rawPassword) {
        if (StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("新密码不能为空");
        }
        requireUser(userId);
        SysUser update = new SysUser();
        update.setUserId(userId);
        update.setPassword(BCrypt.hashpw(rawPassword));
        update.setUpdateTime(new java.util.Date());
        userMapper.updateById(update);
    }

    /**
     * 删除（级联清数据范围；admin 角色用户受保护）
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId) {
        requireUser(userId);
        if (userId.equals(LoginHelper.getUserId())) {
            throw new ServiceException("不能删除当前登录账号");
        }
        checkNotAdmin(userId, "企业主管理员不可删除");
        userScopeService.removeByUser(userId);
        userService.deleteUserById(userId);
    }

    /**
     * 本企业角色选项（功能权限；含 dataScope 供前端提示「全部数据」）
     */
    public List<Map<String, Object>> roleOptions() {
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getRoleSort))
            .stream().map(role -> {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("roleId", role.getRoleId());
                item.put("roleName", role.getRoleName());
                item.put("roleKey", role.getRoleKey());
                item.put("dataScope", role.getDataScope());
                return item;
            }).toList();
    }

    /**
     * 数据范围勾选树（商家→门店，以及独立的企业仓库分组）
     */
    public List<Map<String, Object>> scopeTree() {
        List<Store> organizations = storeMapper.selectList(new LambdaQueryWrapper<Store>()
            .eq(Store::getStatus, "0").orderByAsc(Store::getId));
        Map<Long, List<Store>> byMerchant = organizations.stream()
            .filter(store -> !"WAREHOUSE".equals(store.getOrgType()) && store.getMerchantId() != null)
            .collect(Collectors.groupingBy(Store::getMerchantId));
        List<Store> warehouses = organizations.stream()
            .filter(store -> "WAREHOUSE".equals(store.getOrgType())).toList();
        List<Merchant> merchants = merchantMapper.selectList(new LambdaQueryWrapper<Merchant>()
            .eq(Merchant::getStatus, "0").orderByAsc(Merchant::getId));
        List<Map<String, Object>> tree = new ArrayList<>();
        for (Merchant merchant : merchants) {
            Map<String, Object> node = new LinkedHashMap<String, Object>();
            node.put("id", "m" + merchant.getId());
            node.put("merchantId", merchant.getId());
            node.put("label", merchant.getName() + "（" + merchant.getCode() + "）");
            List<Map<String, Object>> children = new ArrayList<>();
            for (Store store : byMerchant.getOrDefault(merchant.getId(), List.of())) {
                Map<String, Object> child = new LinkedHashMap<String, Object>();
                child.put("id", "s" + store.getId());
                child.put("storeId", store.getId());
                child.put("label", store.getName() + "（" + store.getCode() + "）");
                children.add(child);
            }
            node.put("children", children);
            tree.add(node);
        }
        if (!warehouses.isEmpty()) {
            Map<String, Object> warehouseGroup = new LinkedHashMap<>();
            warehouseGroup.put("id", "wgroup");
            warehouseGroup.put("label", "企业仓库");
            List<Map<String, Object>> children = new ArrayList<>();
            for (Store warehouse : warehouses) {
                Map<String, Object> child = new LinkedHashMap<>();
                child.put("id", "s" + warehouse.getId());
                child.put("storeId", warehouse.getId());
                child.put("orgType", "WAREHOUSE");
                child.put("label", warehouse.getName() + "（" + warehouse.getCode() + "）");
                children.add(child);
            }
            warehouseGroup.put("children", children);
            tree.add(warehouseGroup);
        }
        return tree;
    }

    private Map<String, Object> assembleRow(SysUser user) {
        List<SysRoleVo> roles = roleMapper.selectRolesByUserId(user.getUserId());
        boolean adminRole = roles.stream().anyMatch(role -> TenantConstants.TENANT_ADMIN_ROLE_KEY.equals(role.getRoleKey()));
        boolean allData = roles.stream().anyMatch(role -> "1".equals(role.getDataScope()));
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("userId", user.getUserId());
        row.put("userName", user.getUserName());
        row.put("nickName", user.getNickName());
        row.put("phonenumber", user.getPhonenumber());
        row.put("status", user.getStatus());
        row.put("remark", user.getRemark());
        row.put("createTime", user.getCreateTime());
        row.put("roleNames", roles.stream().map(SysRoleVo::getRoleName).collect(Collectors.joining("、")));
        row.put("adminRole", adminRole);
        row.put("scopeSummary", allData ? "全部商家与仓库" : scopeSummary(user.getUserId()));
        return row;
    }

    private String scopeSummary(Long userId) {
        var scope = userScopeService.of(userId);
        if (scope.isEmpty()) {
            return "未授权（不可见任何商家）";
        }
        List<String> parts = new ArrayList<>();
        if (!scope.merchantIds().isEmpty()) {
            parts.add(scope.merchantIds().size() + " 个商家");
        }
        if (!scope.storeIds().isEmpty()) {
            List<Store> grantedStores = storeMapper.selectList(new LambdaQueryWrapper<Store>()
                .in(Store::getId, scope.storeIds()));
            long warehouseCount = grantedStores.stream()
                .filter(store -> "WAREHOUSE".equals(store.getOrgType())).count();
            long storeCount = scope.storeIds().size() - warehouseCount;
            if (storeCount > 0) {
                parts.add(storeCount + " 个门店");
            }
            if (warehouseCount > 0) {
                parts.add(warehouseCount + " 个仓库");
            }
        }
        return String.join(" + ", parts);
    }

    private SysUser requireUser(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new ServiceException("用户不存在");
        }
        return user;
    }

    private List<Long> roleIdsOf(Long userId) {
        return userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId))
            .stream().map(SysUserRole::getRoleId).toList();
    }

    private boolean hasAdminRole(Long userId) {
        return roleMapper.selectRolesByUserId(userId).stream()
            .anyMatch(role -> TenantConstants.TENANT_ADMIN_ROLE_KEY.equals(role.getRoleKey()));
    }

    private void checkNotAdmin(Long userId, String message) {
        if (hasAdminRole(userId)) {
            throw new ServiceException(message);
        }
    }

    /**
     * 角色必须属于本企业（防跨租户绑角色）
     */
    /**
     * 角色重绑（删旧插新）：单条插入走 Spring 托管会话，与外层事务同连接，
     * 避免框架 insertUserAuth 的 delete+insertBatch 跨连接自锁（锁等待 50s）
     */
    private void rebindRoles(Long userId, Collection<Long> roleIds) {
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        roleIds.stream().distinct().forEach(roleId -> {
            SysUserRole userRole = new SysUserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(roleId);
            userRoleMapper.insert(userRole);
        });
    }

    private void validateRoles(Collection<Long> roleIds) {
        List<SysRole> roles = roleMapper.selectList(new LambdaQueryWrapper<SysRole>()
            .in(SysRole::getRoleId, roleIds));
        Set<Long> found = roles.stream().map(SysRole::getRoleId).collect(Collectors.toSet());
        for (Long roleId : roleIds) {
            if (!found.contains(roleId)) {
                throw new ServiceException("角色不存在或不属于本企业：" + roleId);
            }
        }
    }

    /**
     * 授权的商家/门店必须存在于本企业
     */
    private void validateScopeTargets(Collection<Long> merchantIds, Collection<Long> storeIds) {
        if (merchantIds != null && !merchantIds.isEmpty()) {
            long count = merchantMapper.selectCount(new LambdaQueryWrapper<Merchant>()
                .in(Merchant::getId, merchantIds));
            if (count != merchantIds.stream().distinct().count()) {
                throw new ServiceException("存在无效的授权商家");
            }
        }
        if (storeIds != null && !storeIds.isEmpty()) {
            long count = storeMapper.selectCount(new LambdaQueryWrapper<Store>()
                .in(Store::getId, storeIds));
            if (count != storeIds.stream().distinct().count()) {
                throw new ServiceException("存在无效的授权门店");
            }
        }
    }

    /**
     * 企业默认部门（开户自动创建的公司部门，parent_id=0）
     */
    private Long defaultDeptId() {
        SysDept dept = deptMapper.selectOne(new LambdaQueryWrapper<SysDept>()
            .eq(SysDept::getParentId, 0L).orderByAsc(SysDept::getDeptId).last("limit 1"));
        if (dept == null) {
            throw new ServiceException("企业默认部门不存在，请联系平台");
        }
        return dept.getDeptId();
    }
}

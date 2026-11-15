package org.dromara.fawrs.platform.subuser;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.constant.SystemConstants;
import org.dromara.common.core.constant.TenantConstants;
import org.dromara.common.core.enums.UserType;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.GlobalAccountService;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.platform.PlatformGuard;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.fawrs.scope.TenantScope;
import org.dromara.system.domain.SysRole;
import org.dromara.system.domain.SysTenant;
import org.dromara.system.domain.SysUser;
import org.dromara.system.domain.SysUserRole;
import org.dromara.system.domain.bo.SysUserBo;
import org.dromara.system.domain.vo.SysRoleVo;
import org.dromara.system.mapper.SysRoleMapper;
import org.dromara.system.mapper.SysTenantMapper;
import org.dromara.system.mapper.SysUserMapper;
import org.dromara.system.mapper.SysUserRoleMapper;
import org.dromara.system.service.ISysUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 平台子账号与代理商管理（平台运营-平台子账号）
 * 建人复用框架 SysUserService（挂当前操作人部门）+ 角色绑定 + 企业数据范围 + 开户配额
 * 规则：roleIds ⊆ 平台角色；superadmin 角色用户受保护；空范围=看不到任何企业；
 * 配额 tenant_quota=名下企业数上限（-1 不限，0 不可开）；开户自动占 1 格
 */
@Service
@RequiredArgsConstructor
public class PlatformSubUserService {

    private final ISysUserService userService;
    private final GlobalAccountService globalAccountService;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysTenantMapper sysTenantMapper;
    private final PlatformScopeService platformScopeService;

    /**
     * 子账号分页（含角色名/企业范围摘要/配额/保护标记）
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
     * 详情（编辑回显：基本信息 + roleIds + tenantIds + quota）
     */
    public Map<String, Object> detail(Long userId) {
        SysUser user = requireUser(userId);
        TenantScope scope = platformScopeService.of(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userId", user.getUserId());
        result.put("userName", user.getUserName());
        result.put("nickName", user.getNickName());
        result.put("phonenumber", user.getPhonenumber());
        result.put("status", user.getStatus());
        result.put("remark", user.getRemark());
        result.put("roleIds", roleIdsOf(userId));
        result.put("tenantIds", scope.tenantIds());
        result.put("quota", scope.quota());
        result.put("superAdmin", hasSuperAdminRole(userId));
        return result;
    }

    /**
     * 创建平台子账号（用户 + 角色 + 企业范围 + 配额，同事务）
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(String userName, String nickName, String rawPassword, String phonenumber,
                       String remark, Collection<Long> roleIds, Collection<String> tenantIds, Integer quota) {
        if (StringUtils.isBlank(userName) || StringUtils.isBlank(nickName) || StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("登录账号/姓名/初始密码不能为空");
        }
        if (roleIds == null || roleIds.isEmpty()) {
            throw new ServiceException("必须选择一个角色（功能权限）");
        }
        SysUserBo bo = new SysUserBo();
        bo.setUserName(userName);
                globalAccountService.assertUsernameGloballyFree(bo.getUserName());
        validateRoles(roleIds);
        validateTenants(tenantIds);

        bo.setNickName(nickName);
        bo.setPhonenumber(phonenumber);
        bo.setRemark(remark);
        bo.setPassword(BCrypt.hashpw(rawPassword));
        bo.setDeptId(LoginHelper.getLoginUser().getDeptId());
        bo.setRoleIds(roleIds.toArray(new Long[0]));
        bo.setUserType(UserType.SYS_USER.getUserType());
        bo.setStatus("0");
        userService.insertUser(bo);
        platformScopeService.replaceScopes(bo.getUserId(), tenantIds);
        platformScopeService.saveQuota(bo.getUserId(), quota == null ? -1 : quota);
        return bo.getUserId();
    }

    /**
     * 编辑（基本信息 + 角色 + 企业范围 + 配额；superadmin 用户禁改角色/范围）
     */
    @Transactional(rollbackFor = Exception.class)
    public void edit(Long userId, String nickName, String phonenumber, String remark,
                     Collection<Long> roleIds, Collection<String> tenantIds, Integer quota) {
        SysUser user = requireUser(userId);
        boolean superAdmin = hasSuperAdminRole(userId);
        if (superAdmin && roleIds != null) {
            throw new ServiceException("平台主管理员的角色不可在此修改");
        }
        if (roleIds != null) {
            if (roleIds.isEmpty()) {
                throw new ServiceException("必须选择一个角色（功能权限）");
            }
            validateRoles(roleIds);
        }
        validateTenants(tenantIds);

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
        if (!superAdmin) {
            if (tenantIds != null) {
                platformScopeService.replaceScopes(userId, tenantIds);
            }
            if (quota != null) {
                platformScopeService.saveQuota(userId, quota);
            }
        }
    }

    /**
     * 停用/恢复（superadmin 受保护）
     */
    public void changeStatus(Long userId, String status) {
        if (!StringUtils.equalsAny(status, "0", "1")) {
            throw new ServiceException("状态值不正确");
        }
        requireUser(userId);
        checkNotSuperAdmin(userId, "平台主管理员不可停用");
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
     * 删除（级联清范围与配额；superadmin 受保护）
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId) {
        requireUser(userId);
        if (userId.equals(LoginHelper.getUserId())) {
            throw new ServiceException("不能删除当前登录账号");
        }
        checkNotSuperAdmin(userId, "平台主管理员不可删除");
        platformScopeService.removeByUser(userId);
        userService.deleteUserById(userId);
    }

    /**
     * 平台角色选项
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
     * 企业选项（授权勾选；跨租户查询）
     */
    public List<Map<String, Object>> tenantOptions() {
        return TenantHelper.ignore(() -> {
            List<SysTenant> tenants = sysTenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
                .ne(SysTenant::getTenantId, PlatformGuard.PLATFORM_TENANT)
                .orderByAsc(SysTenant::getId));
            List<Map<String, Object>> options = new ArrayList<>();
            for (SysTenant tenant : tenants) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("tenantId", tenant.getTenantId());
                item.put("companyName", tenant.getCompanyName());
                item.put("status", tenant.getStatus());
                options.add(item);
            }
            return options;
        });
    }

    private Map<String, Object> assembleRow(SysUser user) {
        List<SysRoleVo> roles = roleMapper.selectRolesByUserId(user.getUserId());
        boolean superAdmin = roles.stream().anyMatch(role -> TenantConstants.SUPER_ADMIN_ROLE_KEY.equals(role.getRoleKey()));
        boolean allData = roles.stream().anyMatch(role -> "1".equals(role.getDataScope()));
        TenantScope scope = platformScopeService.of(user.getUserId());
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("userId", user.getUserId());
        row.put("userName", user.getUserName());
        row.put("nickName", user.getNickName());
        row.put("phonenumber", user.getPhonenumber());
        row.put("status", user.getStatus());
        row.put("remark", user.getRemark());
        row.put("createTime", user.getCreateTime());
        row.put("roleNames", roles.stream().map(SysRoleVo::getRoleName).collect(Collectors.joining("、")));
        row.put("superAdmin", superAdmin);
        row.put("scopeSummary", allData ? "全部企业"
            : scope.isEmpty() ? "未授权（不可见任何企业）" : scope.tenantIds().size() + " 个企业");
        row.put("quota", scope.quota());
        return row;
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

    private boolean hasSuperAdminRole(Long userId) {
        return roleMapper.selectRolesByUserId(userId).stream()
            .anyMatch(role -> TenantConstants.SUPER_ADMIN_ROLE_KEY.equals(role.getRoleKey()));
    }

    private void checkNotSuperAdmin(Long userId, String message) {
        if (hasSuperAdminRole(userId)) {
            throw new ServiceException(message);
        }
    }

    /**
     * 角色必须属于平台租户（防绑到其他租户角色）
     */
    private void validateRoles(Collection<Long> roleIds) {
        if (roleIds.contains(SystemConstants.SUPER_ADMIN_ID)) {
            throw new ServiceException("不允许分配超级管理员角色");
        }
        List<SysRole> roles = roleMapper.selectList(new LambdaQueryWrapper<SysRole>()
            .in(SysRole::getRoleId, roleIds));
        Set<Long> found = roles.stream().map(SysRole::getRoleId).collect(Collectors.toSet());
        for (Long roleId : roleIds) {
            if (!found.contains(roleId)) {
                throw new ServiceException("角色不存在或不属于平台：" + roleId);
            }
        }
    }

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

    /**
     * 授权企业必须存在（跨租户校验）
     */
    private void validateTenants(Collection<String> tenantIds) {
        if (tenantIds == null || tenantIds.isEmpty()) {
            return;
        }
        long count = TenantHelper.ignore(() -> sysTenantMapper.selectCount(new LambdaQueryWrapper<SysTenant>()
            .in(SysTenant::getTenantId, tenantIds)
            .ne(SysTenant::getTenantId, PlatformGuard.PLATFORM_TENANT)));
        if (count != tenantIds.stream().distinct().count()) {
            throw new ServiceException("存在无效的授权企业");
        }
    }
}

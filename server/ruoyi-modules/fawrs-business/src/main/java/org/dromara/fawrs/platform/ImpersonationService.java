package org.dromara.fawrs.platform;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.IdUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.dto.PostDTO;
import org.dromara.common.core.domain.dto.RoleDTO;
import org.dromara.common.core.domain.model.LoginUser;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.ServletUtils;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.scope.PlatformScopeService;
import org.dromara.system.domain.vo.SysDeptVo;
import org.dromara.system.domain.vo.SysPostVo;
import org.dromara.system.domain.vo.SysRoleVo;
import org.dromara.system.domain.vo.SysUserVo;
import org.dromara.system.service.ISysDeptService;
import org.dromara.system.service.ISysPermissionService;
import org.dromara.system.service.ISysPostService;
import org.dromara.system.service.ISysRoleService;
import org.dromara.system.service.ISysUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ImpersonationService {

    public static final String SESSION_KEY = "platformImpersonation";
    public static final int EXPIRE_SECONDS = 1800;
    private static final String ADMIN_CLIENT_ID = "e5cd7e4891bf95d1d19206ce24a7b32e";

    private final JdbcTemplate jdbcTemplate;
    private final PlatformScopeService platformScopeService;
    private final ISysUserService userService;
    private final ISysPermissionService permissionService;
    private final ISysRoleService roleService;
    private final ISysPostService postService;
    private final ISysDeptService deptService;

    public Map<String, Object> start(String targetTenantId, String reason) {
        PlatformGuard.requirePlatform();
        if (PlatformGuard.PLATFORM_TENANT.equals(targetTenantId)) {
            throw new ServiceException("不能代操作平台总公司", 403);
        }
        if (StpUtil.getTokenSession().get(SESSION_KEY) != null) {
            throw new ServiceException("当前已处于企业代操作状态，请先返回平台", 409);
        }
        platformScopeService.checkTenantVisible(platformScopeService.current(), targetTenantId);
        Map<String, Object> tenant = findTenant(targetTenantId);
        if (tenant == null) {
            throw new ServiceException("目标企业不存在", 404);
        }
        if (!"0".equals(String.valueOf(tenant.get("status"))) || "1".equals(String.valueOf(tenant.get("del_flag")))) {
            throw new ServiceException("目标企业已停用，不能进入", 409);
        }
        Map<String, Object> targetAdmin = findTargetAdmin(targetTenantId);
        if (targetAdmin == null) {
            throw new ServiceException("目标企业没有可用的管理员账号", 409);
        }
        Long targetUserId = ((Number) targetAdmin.get("user_id")).longValue();
        LoginUser loginUser = buildLoginUser(targetTenantId, targetUserId);
        long auditId = IdUtil.getSnowflakeNextId();
        long operatorId = LoginHelper.getUserId();
        String operatorName = LoginHelper.getUsername();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusSeconds(EXPIRE_SECONDS);
        HttpServletRequest request = ServletUtils.getRequest();
        String ip = request == null ? null : ServletUtils.getClientIP(request);
        String userAgent = request == null ? null : StringUtils.substring(request.getHeader("User-Agent"), 0, 500);

        SaLoginParameter parameter = new SaLoginParameter()
            .setDeviceType("pc")
            .setTimeout(EXPIRE_SECONDS)
            .setActiveTimeout(-1L)
            .setExtra(LoginHelper.CLIENT_KEY, ADMIN_CLIENT_ID);
        LoginHelper.login(loginUser, parameter);

        Map<String, Object> marker = new HashMap<>();
        marker.put("auditId", auditId);
        marker.put("platformUserId", operatorId);
        marker.put("platformUsername", operatorName);
        marker.put("targetTenantId", targetTenantId);
        marker.put("targetCompanyName", tenant.get("company_name"));
        marker.put("targetUserId", targetUserId);
        marker.put("targetUsername", loginUser.getUsername());
        marker.put("expireTime", expireTime.toString());
        StpUtil.getTokenSession().set(SESSION_KEY, marker);

        jdbcTemplate.update("insert into platform_impersonation_log "
                + "(id,tenant_id,platform_user_id,platform_username,target_tenant_id,target_user_id,"
                + "target_username,reason,ip,user_agent,status,expire_time,create_time,update_time) "
                + "values (?, '000000', ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?)",
            auditId, operatorId, operatorName, targetTenantId, targetUserId, loginUser.getUsername(),
            StringUtils.substring(reason, 0, 255), ip, userAgent, expireTime, now, now);

        Map<String, Object> result = new HashMap<>();
        result.put("access_token", StpUtil.getTokenValue());
        result.put("expiresIn", EXPIRE_SECONDS);
        result.put("impersonationId", auditId);
        result.put("tenantId", targetTenantId);
        result.put("companyName", tenant.get("company_name"));
        result.put("username", loginUser.getUsername());
        result.put("platformUsername", operatorName);
        return result;
    }

    public Map<String, Object> current() {
        Object value = StpUtil.getTokenSession().get(SESSION_KEY);
        if (!(value instanceof Map<?, ?> marker)) {
            return Map.of("active", false);
        }
        Map<String, Object> result = new HashMap<>();
        result.put("active", true);
        marker.forEach((key, item) -> result.put(String.valueOf(key), item));
        return result;
    }

    public Map<String, Object> exit() {
        Object value = StpUtil.getTokenSession().get(SESSION_KEY);
        if (!(value instanceof Map<?, ?> marker)) {
            throw new ServiceException("当前会话不是平台代操作会话", 409);
        }
        long auditId = ((Number) marker.get("auditId")).longValue();
        String targetTenantId = String.valueOf(marker.get("targetTenantId"));
        jdbcTemplate.update("update platform_impersonation_log set status = 'EXITED', logout_time = ?, "
            + "update_time = ? where id = ? and status = 'ACTIVE'", LocalDateTime.now(), LocalDateTime.now(), auditId);
        StpUtil.logout();
        return Map.of("exited", true, "tenantId", targetTenantId);
    }

    private LoginUser buildLoginUser(String tenantId, Long userId) {
        return TenantHelper.dynamic(tenantId, () -> {
            SysUserVo user = userService.selectUserById(userId);
            if (user == null || !tenantId.equals(user.getTenantId()) || !"0".equals(user.getStatus())) {
                throw new ServiceException("目标管理员不存在或已停用", 409);
            }
            LoginUser loginUser = new LoginUser();
            loginUser.setTenantId(user.getTenantId());
            loginUser.setUserId(user.getUserId());
            loginUser.setDeptId(user.getDeptId());
            loginUser.setUsername(user.getUserName());
            loginUser.setNickname(user.getNickName());
            loginUser.setUserType(user.getUserType());
            loginUser.setMenuPermission(permissionService.getMenuPermission(userId));
            loginUser.setRolePermission(permissionService.getRolePermission(userId));
            if (user.getDeptId() != null) {
                SysDeptVo dept = deptService.selectDeptById(user.getDeptId());
                if (dept != null) {
                    loginUser.setDeptName(dept.getDeptName());
                    loginUser.setDeptCategory(dept.getDeptCategory());
                }
            }
            List<SysRoleVo> roles = roleService.selectRolesByUserId(userId);
            List<SysPostVo> posts = postService.selectPostsByUserId(userId);
            loginUser.setRoles(BeanUtil.copyToList(roles, RoleDTO.class));
            loginUser.setPosts(BeanUtil.copyToList(posts, PostDTO.class));
            loginUser.setClientKey(ADMIN_CLIENT_ID);
            loginUser.setDeviceType("pc");
            loginUser.setLoginTime(System.currentTimeMillis());
            return loginUser;
        });
    }

    private Map<String, Object> findTenant(String tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
            "select tenant_id,company_name,status,del_flag from sys_tenant where tenant_id = ? limit 1", tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> findTargetAdmin(String tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
            "select u.user_id,u.user_name from sys_user u "
                + "join sys_user_role ur on ur.user_id = u.user_id "
                + "join sys_role r on r.role_id = ur.role_id "
                + "where u.tenant_id = ? and r.tenant_id = ? and r.role_key = 'admin' "
                + "and u.status = '0' and u.del_flag = '0' and r.status = '0' and r.del_flag = '0' "
                + "order by u.user_id limit 1", tenantId, tenantId);
        return rows.isEmpty() ? null : rows.get(0);
    }
}

package org.dromara.fawrs.scope;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.scope.domain.PlatformUserExt;
import org.dromara.fawrs.scope.domain.UserTenantScope;
import org.dromara.fawrs.scope.mapper.PlatformUserExtMapper;
import org.dromara.fawrs.scope.mapper.UserTenantScopeMapper;
import org.dromara.system.domain.vo.SysRoleVo;
import org.dromara.system.mapper.SysRoleMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 平台子账号数据范围服务（M11-11.1b，与 UserScopeService 同构，目标=企业租户）
 * 判定：用户任一角色 data_scope=1（全部数据权限）→ 全部企业；否则读用户级企业授权表
 * 配额：tenant_quota=名下企业数上限（-1 不限；无 ext 行默认 0 不可开）；开户自动占 1 格
 */
@Service
@RequiredArgsConstructor
public class PlatformScopeService {

    /**
     * 框架角色「全部数据权限」标识（DataScopeType.ALL）
     */
    private static final String DATA_SCOPE_ALL = "1";

    private final UserTenantScopeMapper tenantScopeMapper;
    private final PlatformUserExtMapper userExtMapper;
    private final SysRoleMapper roleMapper;

    /**
     * 当前登录平台用户的数据范围
     * 非平台上下文（企业租户侧共享服务调用）不限制——租户侧由租户拦截器天然隔离
     */
    public TenantScope current() {
        if (!org.dromara.fawrs.platform.PlatformGuard.PLATFORM_TENANT.equals(LoginHelper.getTenantId())) {
            return TenantScope.unrestricted();
        }
        return of(LoginHelper.getUserId());
    }

    /**
     * 指定用户的数据范围
     */
    public TenantScope of(Long userId) {
        List<SysRoleVo> roles = roleMapper.selectRolesByUserId(userId);
        boolean all = roles.stream().anyMatch(role -> DATA_SCOPE_ALL.equals(role.getDataScope()));
        if (all) {
            return TenantScope.unrestricted();
        }
        Set<String> tenantIds = tenantScopeMapper.selectList(new LambdaQueryWrapper<UserTenantScope>()
                .eq(UserTenantScope::getUserId, userId))
            .stream().map(UserTenantScope::getScopedTenantId).collect(Collectors.toSet());
        return TenantScope.of(tenantIds, quotaOf(userId));
    }

    /**
     * 租户表过滤：tenant_id IN 授权企业集
     */
    public <T> void applyTenantQuery(LambdaQueryWrapper<T> wrapper, SFunction<T, ?> tenantColumn, TenantScope scope) {
        if (scope.all()) {
            return;
        }
        if (scope.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.in(tenantColumn, scope.tenantIds());
    }

    /**
     * QueryWrapper（聚合 SQL selectMaps）版
     */
    public void applyTenantQuery(QueryWrapper<?> wrapper, String tenantColumn, TenantScope scope) {
        if (scope.all()) {
            return;
        }
        if (scope.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.in(tenantColumn, scope.tenantIds());
    }

    /**
     * 越权 403
     */
    public void checkTenantVisible(TenantScope scope, String tenantId) {
        if (!scope.tenantVisible(tenantId)) {
            throw new ServiceException("无权查看该企业", 403);
        }
    }

    /**
     * 开户前置配额校验（空集可开第一户，开户后自动授权）
     */
    public void assertCanOpen(TenantScope scope) {
        if (scope.all()) {
            return;
        }
        if (scope.quotaReached()) {
            throw new ServiceException("开户数已达配额上限（" + scope.quota() + " 户），请联系平台管理员提升配额");
        }
    }

    /**
     * 开户成功自动授权给创建者（幂等）
     */
    public void grantTenant(Long userId, String scopedTenantId) {
        boolean exists = tenantScopeMapper.exists(new LambdaQueryWrapper<UserTenantScope>()
            .eq(UserTenantScope::getUserId, userId)
            .eq(UserTenantScope::getScopedTenantId, scopedTenantId));
        if (exists) {
            return;
        }
        UserTenantScope row = new UserTenantScope();
        row.setTenantId(LoginHelper.getTenantId());
        row.setUserId(userId);
        row.setScopedTenantId(scopedTenantId);
        row.setCreateBy(LoginHelper.getUserId());
        row.setCreateTime(LocalDateTime.now());
        tenantScopeMapper.insert(row);
    }

    /**
     * 覆盖式写入企业授权（子账号保存；同事务由调用方保证）
     */
    public void replaceScopes(Long userId, Collection<String> tenantIds) {
        String tenantId = LoginHelper.getTenantId();
        Long operator = LoginHelper.getUserId();
        tenantScopeMapper.delete(new LambdaQueryWrapper<UserTenantScope>()
            .eq(UserTenantScope::getUserId, userId));
        if (tenantIds != null) {
            tenantIds.stream().distinct().forEach(scopedTenantId -> {
                UserTenantScope row = new UserTenantScope();
                row.setTenantId(tenantId);
                row.setUserId(userId);
                row.setScopedTenantId(scopedTenantId);
                row.setCreateBy(operator);
                row.setCreateTime(LocalDateTime.now());
                tenantScopeMapper.insert(row);
            });
        }
    }

    /**
     * 保存开户配额（无行插入，有行更新）
     */
    public void saveQuota(Long userId, int quota) {
        PlatformUserExt ext = userExtMapper.selectById(userId);
        if (ext == null) {
            ext = new PlatformUserExt();
            ext.setUserId(userId);
            ext.setTenantId(LoginHelper.getTenantId());
            ext.setTenantQuota(quota);
            ext.setCreateBy(LoginHelper.getUserId());
            ext.setCreateTime(LocalDateTime.now());
            userExtMapper.insert(ext);
        } else {
            PlatformUserExt update = new PlatformUserExt();
            update.setUserId(userId);
            update.setTenantQuota(quota);
            update.setUpdateTime(LocalDateTime.now());
            userExtMapper.updateById(update);
        }
    }

    /**
     * 配额读取（无 ext 行默认 0=不可开，安全方向）
     */
    public int quotaOf(Long userId) {
        PlatformUserExt ext = userExtMapper.selectById(userId);
        return ext == null || ext.getTenantQuota() == null ? 0 : ext.getTenantQuota();
    }

    /**
     * 清空用户授权与配额（用户删除时调用）
     */
    public void removeByUser(Long userId) {
        tenantScopeMapper.delete(new LambdaQueryWrapper<UserTenantScope>()
            .eq(UserTenantScope::getUserId, userId));
        userExtMapper.deleteById(userId);
    }

    /**
     * 级联清理（企业删除时调用）
     */
    public void removeByTenant(String scopedTenantId) {
        tenantScopeMapper.delete(new LambdaQueryWrapper<UserTenantScope>()
            .eq(UserTenantScope::getScopedTenantId, scopedTenantId));
    }
}

package org.dromara.fawrs.scope;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.domain.UserMerchantScope;
import org.dromara.fawrs.scope.domain.UserStoreScope;
import org.dromara.fawrs.scope.mapper.UserMerchantScopeMapper;
import org.dromara.fawrs.scope.mapper.UserStoreScopeMapper;
import org.dromara.system.domain.vo.SysRoleVo;
import org.dromara.system.mapper.SysRoleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 子账号数据范围服务（M11-11.1）
 * 判定：用户任一角色 data_scope=1（全部数据权限）→ 全部商家；否则读用户级商家/门店授权表
 * 语义：可见=授权商家全部数据 ∪ 授权门店数据；空集=不可见（空≠全部）
 */
@Service
@RequiredArgsConstructor
public class UserScopeService {

    /**
     * 框架角色「全部数据权限」标识（DataScopeType.ALL）
     */
    private static final String DATA_SCOPE_ALL = "1";

    private final UserMerchantScopeMapper merchantScopeMapper;
    private final UserStoreScopeMapper storeScopeMapper;
    private final StoreMapper storeMapper;
    private final SysRoleMapper roleMapper;

    /**
     * 当前登录用户的数据范围
     */
    public UserScope current() {
        return of(LoginHelper.getUserId());
    }

    /**
     * 指定用户的数据范围
     */
    public UserScope of(Long userId) {
        List<SysRoleVo> roles = roleMapper.selectRolesByUserId(userId);
        boolean all = roles.stream().anyMatch(role -> DATA_SCOPE_ALL.equals(role.getDataScope()));
        if (all) {
            return UserScope.unrestricted();
        }
        Set<Long> merchantIds = merchantScopeMapper.selectList(new LambdaQueryWrapper<UserMerchantScope>()
                .eq(UserMerchantScope::getUserId, userId))
            .stream().map(UserMerchantScope::getMerchantId).collect(Collectors.toSet());
        Set<Long> storeIds = storeScopeMapper.selectList(new LambdaQueryWrapper<UserStoreScope>()
                .eq(UserStoreScope::getUserId, userId))
            .stream().map(UserStoreScope::getStoreId).collect(Collectors.toSet());
        Set<Long> visibleMerchantIds = new HashSet<>(merchantIds);
        if (!storeIds.isEmpty()) {
            storeMapper.selectList(new LambdaQueryWrapper<Store>().in(Store::getId, storeIds))
                .stream().map(Store::getMerchantId).filter(java.util.Objects::nonNull)
                .forEach(visibleMerchantIds::add);
        }
        return UserScope.of(merchantIds, storeIds, visibleMerchantIds);
    }

    /**
     * 商家表过滤：id IN 可见商家集
     */
    public <T> void applyMerchantQuery(LambdaQueryWrapper<T> wrapper, SFunction<T, ?> idColumn, UserScope scope) {
        if (scope.all()) {
            return;
        }
        if (scope.visibleMerchantIds().isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.in(idColumn, scope.visibleMerchantIds());
    }

    /**
     * 门店级数据过滤（store/sale_order 等：merchant_id IN 授权商家 OR store_id/id IN 授权门店）
     *
     * @param merchantColumn 商家外键列
     * @param storeColumn    门店过滤列（store 表传主键 id，单据表传 store_id）
     */
    public <T> void applyStoreQuery(LambdaQueryWrapper<T> wrapper, SFunction<T, ?> merchantColumn,
                                    SFunction<T, ?> storeColumn, UserScope scope) {
        if (scope.all()) {
            return;
        }
        if (scope.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.and(w -> {
            w.in(!scope.merchantIds().isEmpty(), merchantColumn, scope.merchantIds());
            if (!scope.storeIds().isEmpty()) {
                w.or(!scope.merchantIds().isEmpty()).in(storeColumn, scope.storeIds());
            }
        });
    }

    /**
     * QueryWrapper（聚合 SQL selectMaps）版门店级过滤
     */
    public void applyStoreQuery(QueryWrapper<?> wrapper, String merchantColumn, String storeColumn, UserScope scope) {
        if (scope.all()) {
            return;
        }
        if (scope.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.and(w -> {
            w.in(!scope.merchantIds().isEmpty(), merchantColumn, scope.merchantIds());
            if (!scope.storeIds().isEmpty()) {
                w.or(!scope.merchantIds().isEmpty()).in(storeColumn, scope.storeIds());
            }
        });
    }

    /**
     * 门店级过滤 SQL 片段（inSql 子查询用，如退货单按 sale_order 归属过滤）
     */
    public String storeScopeSql(UserScope scope, String merchantColumn, String storeColumn) {
        if (scope.all()) {
            return "1 = 1";
        }
        if (scope.isEmpty()) {
            return "1 = 0";
        }
        StringBuilder sql = new StringBuilder("(");
        if (!scope.merchantIds().isEmpty()) {
            sql.append(merchantColumn).append(" in (").append(joinIds(scope.merchantIds())).append(")");
        }
        if (!scope.storeIds().isEmpty()) {
            if (!scope.merchantIds().isEmpty()) {
                sql.append(" or ");
            }
            sql.append(storeColumn).append(" in (").append(joinIds(scope.storeIds())).append(")");
        }
        return sql.append(")").toString();
    }

    /**
     * 详情越权 403
     */
    public void checkStoreVisible(UserScope scope, Long merchantId, Long storeId) {
        if (!scope.storeVisible(merchantId, storeId)) {
            throw new ServiceException("无权查看该数据", 403);
        }
    }

    public void checkMerchantVisible(UserScope scope, Long merchantId) {
        if (!scope.merchantVisible(merchantId)) {
            throw new ServiceException("无权查看该数据", 403);
        }
    }

    /**
     * 覆盖式写入用户授权（子账号保存；同事务由调用方保证）
     */
    public void replaceScopes(Long userId, Collection<Long> merchantIds, Collection<Long> storeIds) {
        String tenantId = LoginHelper.getTenantId();
        Long operator = LoginHelper.getUserId();
        merchantScopeMapper.delete(new LambdaQueryWrapper<UserMerchantScope>()
            .eq(UserMerchantScope::getUserId, userId));
        storeScopeMapper.delete(new LambdaQueryWrapper<UserStoreScope>()
            .eq(UserStoreScope::getUserId, userId));
        if (merchantIds != null) {
            merchantIds.stream().distinct().forEach(merchantId -> {
                UserMerchantScope row = new UserMerchantScope();
                row.setTenantId(tenantId);
                row.setUserId(userId);
                row.setMerchantId(merchantId);
                row.setCreateBy(operator);
                row.setCreateTime(LocalDateTime.now());
                merchantScopeMapper.insert(row);
            });
        }
        if (storeIds != null) {
            storeIds.stream().distinct().forEach(storeId -> {
                UserStoreScope row = new UserStoreScope();
                row.setTenantId(tenantId);
                row.setUserId(userId);
                row.setStoreId(storeId);
                row.setCreateBy(operator);
                row.setCreateTime(LocalDateTime.now());
                storeScopeMapper.insert(row);
            });
        }
    }

    /**
     * 受限创建者新建商家自动授权给自己（幂等）
     */
    public void grantMerchant(Long userId, Long merchantId) {
        boolean exists = merchantScopeMapper.exists(new LambdaQueryWrapper<UserMerchantScope>()
            .eq(UserMerchantScope::getUserId, userId)
            .eq(UserMerchantScope::getMerchantId, merchantId));
        if (exists) {
            return;
        }
        UserMerchantScope row = new UserMerchantScope();
        row.setTenantId(LoginHelper.getTenantId());
        row.setUserId(userId);
        row.setMerchantId(merchantId);
        row.setCreateBy(LoginHelper.getUserId());
        row.setCreateTime(LocalDateTime.now());
        merchantScopeMapper.insert(row);
    }

    /**
     * 受限创建者新建门店/仓库后自动授权给自己（幂等）。
     */
    public void grantStore(Long userId, Long storeId) {
        boolean exists = storeScopeMapper.exists(new LambdaQueryWrapper<UserStoreScope>()
            .eq(UserStoreScope::getUserId, userId)
            .eq(UserStoreScope::getStoreId, storeId));
        if (exists) {
            return;
        }
        UserStoreScope row = new UserStoreScope();
        row.setTenantId(LoginHelper.getTenantId());
        row.setUserId(userId);
        row.setStoreId(storeId);
        row.setCreateBy(LoginHelper.getUserId());
        row.setCreateTime(LocalDateTime.now());
        storeScopeMapper.insert(row);
    }

    /**
     * 级联清理（商家/门店删除时调用）
     */
    public void removeByMerchant(Long merchantId) {
        merchantScopeMapper.delete(new LambdaQueryWrapper<UserMerchantScope>()
            .eq(UserMerchantScope::getMerchantId, merchantId));
    }

    public void removeByStore(Long storeId) {
        storeScopeMapper.delete(new LambdaQueryWrapper<UserStoreScope>()
            .eq(UserStoreScope::getStoreId, storeId));
    }

    /**
     * 清空用户授权（用户删除时调用）
     */
    public void removeByUser(Long userId) {
        merchantScopeMapper.delete(new LambdaQueryWrapper<UserMerchantScope>()
            .eq(UserMerchantScope::getUserId, userId));
        storeScopeMapper.delete(new LambdaQueryWrapper<UserStoreScope>()
            .eq(UserStoreScope::getUserId, userId));
    }

    private String joinIds(Collection<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}

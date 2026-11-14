package org.dromara.fawrs.scope;

import java.util.Set;

/**
 * 平台子账号数据范围（M11-11.1b；角色定功能、用户定数据；空集=不可见）
 *
 * @param all       全部企业（用户任一角色 data_scope=1）
 * @param tenantIds 授权管理的企业租户id集
 * @param quota     开户配额（名下企业数上限；-1 不限，缺省 0 不可开）
 */
public record TenantScope(boolean all, Set<String> tenantIds, int quota) {

    public static TenantScope unrestricted() {
        return new TenantScope(true, Set.of(), -1);
    }

    public static TenantScope of(Set<String> tenantIds, int quota) {
        return new TenantScope(false, tenantIds, quota);
    }

    /**
     * 空集：看不到任何企业（空≠全部，语义严格区分）
     */
    public boolean isEmpty() {
        return !all && tenantIds.isEmpty();
    }

    public boolean tenantVisible(String tenantId) {
        return all || (tenantId != null && tenantIds.contains(tenantId));
    }

    /**
     * 配额已满（名下企业数达上限）
     */
    public boolean quotaReached() {
        return !all && quota >= 0 && tenantIds.size() >= quota;
    }
}

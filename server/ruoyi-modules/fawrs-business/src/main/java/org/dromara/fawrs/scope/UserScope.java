package org.dromara.fawrs.scope;

import java.util.Set;

/**
 * 子账号数据范围（角色定功能、用户定数据；空集=不可见）
 *
 * @param all                 全部商家（用户任一角色 data_scope=1）
 * @param merchantIds         直接授权的商家
 * @param storeIds            直接授权的门店
 * @param visibleMerchantIds  可见商家集 = merchantIds ∪ storeIds 所属商家（merchant 表过滤用）
 */
public record UserScope(boolean all, Set<Long> merchantIds, Set<Long> storeIds, Set<Long> visibleMerchantIds) {

    public static UserScope unrestricted() {
        return new UserScope(true, Set.of(), Set.of(), Set.of());
    }

    public static UserScope of(Set<Long> merchantIds, Set<Long> storeIds, Set<Long> visibleMerchantIds) {
        return new UserScope(false, merchantIds, storeIds, visibleMerchantIds);
    }

    /**
     * 空集：什么都看不到（空≠全部，语义严格区分）
     */
    public boolean isEmpty() {
        return !all && merchantIds.isEmpty() && storeIds.isEmpty();
    }

    public boolean merchantVisible(Long merchantId) {
        return all || (merchantId != null && visibleMerchantIds.contains(merchantId));
    }

    public boolean storeVisible(Long merchantId, Long storeId) {
        if (all) {
            return true;
        }
        return (merchantId != null && merchantIds.contains(merchantId))
            || (storeId != null && storeIds.contains(storeId));
    }
}

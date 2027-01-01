package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.notify.catalog.NotifyOwnerScope;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotifySubjectService {

    private final StoreMapper storeMapper;

    public ManagedNotifySubject resolve(StoreLoginUser user, Long requestedStoreId) {
        if (user == null || StringUtils.isBlank(user.getTenantId())) {
            throw new ServiceException("登录状态已失效，请重新登录", 401);
        }
        return switch (user.getIdentity()) {
            case StoreIdentities.MERCHANT -> resolveMerchant(user, requestedStoreId);
            case StoreIdentities.STORE -> resolveStore(user, requestedStoreId);
            case StoreIdentities.STAFF -> resolveStaff(user, requestedStoreId);
            case StoreIdentities.EMPLOYEE -> resolveEmployee(user, requestedStoreId);
            default -> throw new ServiceException("当前账号不支持通知偏好设置", 403);
        };
    }

    public List<StoreOption> manageableStores(StoreLoginUser user) {
        if (user == null) {
            return List.of();
        }
        if (StoreIdentities.MERCHANT.equals(user.getIdentity())) {
            requirePositive(user.getMerchantId(), "商家");
            List<Store> stores = TenantHelper.ignore(() -> storeMapper.selectList(
                new LambdaQueryWrapper<Store>()
                    .eq(Store::getTenantId, user.getTenantId())
                    .eq(Store::getMerchantId, user.getMerchantId())
                    .eq(Store::getOrgType, Store.ORG_STORE)
                    .eq(Store::getStatus, "0")
                    .orderByAsc(Store::getId)));
            return stores.stream()
                .map(store -> new StoreOption(store.getId(), store.getCode(), store.getName()))
                .toList();
        }
        if (StoreIdentities.STORE.equals(user.getIdentity()) && user.getStoreId() != null) {
            return List.of(new StoreOption(user.getStoreId(), user.getStoreCode(), user.getStoreName()));
        }
        return Collections.emptyList();
    }

    private ManagedNotifySubject resolveMerchant(StoreLoginUser user, Long requestedStoreId) {
        Long merchantId = requirePositive(user.getMerchantId(), "商家");
        if (requestedStoreId == null) {
            return subject(user, NotifyOwnerScope.MERCHANT, merchantId,
                NotifyPrincipal.MERCHANT, merchantId, user.getDisplayName(), null);
        }
        Store store = TenantHelper.ignore(() -> storeMapper.selectOne(
            new LambdaQueryWrapper<Store>()
                .eq(Store::getId, requestedStoreId)
                .eq(Store::getTenantId, user.getTenantId())
                .eq(Store::getMerchantId, merchantId)
                .eq(Store::getOrgType, Store.ORG_STORE)
                .last("limit 1")));
        if (store == null || !user.getTenantId().equals(store.getTenantId())
            || !merchantId.equals(store.getMerchantId())
            || !Store.ORG_STORE.equals(store.getOrgType())) {
            throw new ServiceException("门店不存在或无权管理", 403);
        }
        return subject(user, NotifyOwnerScope.STORE, store.getId(),
            NotifyPrincipal.STORE, store.getId(), store.getName(), store.getId());
    }

    private ManagedNotifySubject resolveStore(StoreLoginUser user, Long requestedStoreId) {
        Long storeId = requirePositive(user.getStoreId(), "门店");
        if (requestedStoreId != null && !storeId.equals(requestedStoreId)) {
            throw new ServiceException("不能管理其他门店的通知偏好", 403);
        }
        return subject(user, NotifyOwnerScope.STORE, storeId,
            NotifyPrincipal.STORE, storeId, user.getStoreName(), storeId);
    }

    private ManagedNotifySubject resolveStaff(StoreLoginUser user, Long requestedStoreId) {
        if (requestedStoreId != null) {
            throw new ServiceException("店员只能管理本人的通知偏好", 403);
        }
        Long salespersonId = requirePositive(user.getSalespersonId(), "店员");
        return subject(user, NotifyOwnerScope.SELF, salespersonId,
            NotifyPrincipal.SALESPERSON, salespersonId, user.getDisplayName(), user.getStoreId());
    }

    private ManagedNotifySubject resolveEmployee(StoreLoginUser user, Long requestedStoreId) {
        if (requestedStoreId != null) {
            throw new ServiceException("企业员工只能管理本人的通知偏好", 403);
        }
        Long userId = requirePositive(user.getUserId(), "企业员工");
        return subject(user, NotifyOwnerScope.SELF, userId,
            NotifyPrincipal.SYS_USER, userId, user.getDisplayName(), null);
    }

    private Long requirePositive(Long value, String label) {
        if (value == null || value <= 0) {
            throw new ServiceException("当前登录账号缺少" + label + "身份，请重新登录", 403);
        }
        return value;
    }

    private ManagedNotifySubject subject(StoreLoginUser user, String ownerScope, Long ownerId,
                                         String principalType, Long principalId,
                                         String displayName, Long selectedStoreId) {
        return new ManagedNotifySubject(user.getTenantId(), ownerScope, ownerId,
            principalType, principalId, displayName, selectedStoreId);
    }

    public record ManagedNotifySubject(String tenantId, String ownerScope, Long ownerId,
                                       String principalType, Long principalId, String displayName,
                                       Long selectedStoreId) {
    }

    public record StoreOption(Long id, String code, String name) {
    }
}

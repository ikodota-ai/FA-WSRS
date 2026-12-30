package org.dromara.fawrs.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.service.SaleSubmitOptions;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 企业仓库数据权限：功能权限由 Sa-Token 校验，这里只判断仓库数据范围。
 * 仅授权商家不会推导为仓库权限。
 */
@Service
@RequiredArgsConstructor
public class WarehouseAccessService {

    public static final String ORG_TYPE_WAREHOUSE = "WAREHOUSE";

    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    public Store requireWarehouse(StoreLoginUser user, Long warehouseId) {
        if (!StoreIdentities.EMPLOYEE.equals(user.getIdentity())) {
            throw new ServiceException("仅企业员工可操作仓库", 403);
        }
        if (warehouseId == null) {
            throw new ServiceException("请选择仓库");
        }
        UserScope scope = userScopeService.of(user.getUserId());
        if (!scope.all() && !scope.storeIds().contains(warehouseId)) {
            throw new ServiceException("无权操作该仓库", 403);
        }
        Store warehouse = storeMapper.selectById(warehouseId);
        if (warehouse == null || !ORG_TYPE_WAREHOUSE.equals(warehouse.getOrgType())) {
            throw new ServiceException("仓库不存在", 404);
        }
        if (!user.getTenantId().equals(warehouse.getTenantId())) {
            throw new ServiceException("无权操作该仓库", 403);
        }
        if (!"0".equals(warehouse.getStatus())) {
            throw new ServiceException("仓库已停用");
        }
        return warehouse;
    }

    public List<Store> visibleWarehouses(Long userId) {
        UserScope scope = userScopeService.of(userId);
        if (!scope.all() && scope.storeIds().isEmpty()) {
            return List.of();
        }
        LambdaQueryWrapper<Store> wrapper = new LambdaQueryWrapper<Store>()
            .eq(Store::getOrgType, ORG_TYPE_WAREHOUSE)
            .eq(Store::getStatus, "0")
            .orderByAsc(Store::getId);
        if (!scope.all()) {
            wrapper.in(Store::getId, scope.storeIds());
        }
        return storeMapper.selectList(wrapper);
    }

    public Store requireOrderWarehouse(StoreLoginUser user, SaleOrder order, Long requestedWarehouseId) {
        Long actualWarehouseId = order == null ? null : orderWarehouseId(order);
        boolean warehouseSale = order != null
            && SaleSubmitOptions.CHANNEL_WAREHOUSE.equals(order.getBusinessChannel());
        boolean mallShipment = order != null
            && SaleSubmitOptions.CHANNEL_MALL.equals(order.getBusinessChannel())
            && order.getWarehouseId() != null;
        if (order == null || (!warehouseSale && !mallShipment)
            || actualWarehouseId == null
            || !java.util.Objects.equals(user.getTenantId(), order.getTenantId())) {
            throw new ServiceException("只能操作本企业仓库发出的销售单", 403);
        }
        if (requestedWarehouseId != null
            && !requestedWarehouseId.equals(actualWarehouseId)) {
            throw new ServiceException("该销售单不属于当前仓库", 403);
        }
        return requireWarehouse(user, actualWarehouseId);
    }

    public boolean canViewOrder(StoreLoginUser user, SaleOrder order) {
        Long actualWarehouseId = orderWarehouseId(order);
        boolean warehouseSale = order != null
            && SaleSubmitOptions.CHANNEL_WAREHOUSE.equals(order.getBusinessChannel());
        boolean mallShipment = order != null
            && SaleSubmitOptions.CHANNEL_MALL.equals(order.getBusinessChannel())
            && order.getWarehouseId() != null;
        if (!StoreIdentities.EMPLOYEE.equals(user.getIdentity()) || order == null
            || (!warehouseSale && !mallShipment)
            || !java.util.Objects.equals(user.getTenantId(), order.getTenantId())) {
            return false;
        }
        UserScope scope = userScopeService.of(user.getUserId());
        return scope.all() || (actualWarehouseId != null && scope.storeIds().contains(actualWarehouseId));
    }

    private Long orderWarehouseId(SaleOrder order) {
        if (order == null) {
            return null;
        }
        return order.getWarehouseId() != null ? order.getWarehouseId() : order.getStoreId();
    }
}

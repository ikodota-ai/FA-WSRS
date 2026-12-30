package org.dromara.fawrs.sales.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WarehouseOrderQueryService {

    private final WarehouseAccessService warehouseAccess;
    private final SaleOrderMapper orderMapper;
    private final SaleService saleService;

    public TableDataInfo<SaleOrder> page(StoreLoginUser user, Long warehouseId,
                                         LocalDate startDate, LocalDate endDate,
                                         String status, String keyword, PageQuery pageQuery) {
        warehouseAccess.requireWarehouse(user, warehouseId);
        LambdaQueryWrapper<SaleOrder> wrapper = new LambdaQueryWrapper<SaleOrder>()
            .eq(SaleOrder::getBusinessChannel, SaleSubmitOptions.CHANNEL_WAREHOUSE)
            .eq(SaleOrder::getStoreId, warehouseId)
            .ge(startDate != null, SaleOrder::getBizDate, startDate)
            .le(endDate != null, SaleOrder::getBizDate, endDate)
            .eq(StringUtils.isNotBlank(status), SaleOrder::getStatus, status)
            .and(StringUtils.isNotBlank(keyword), query -> query
                .like(SaleOrder::getOrderNo, keyword)
                .or().like(SaleOrder::getExternalOrderNo, keyword))
            .orderByDesc(SaleOrder::getId);
        Page<SaleOrder> page = orderMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    public Map<String, Object> detail(StoreLoginUser user, Long orderId) {
        SaleOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new ServiceException("单据不存在", 404);
        }
        warehouseAccess.requireOrderWarehouse(user, order, null);
        return saleService.detail(orderId, user);
    }
}

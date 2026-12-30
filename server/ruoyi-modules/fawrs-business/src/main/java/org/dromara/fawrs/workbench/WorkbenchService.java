package org.dromara.fawrs.workbench;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.fawrs.masterdata.domain.Product;
import org.dromara.fawrs.masterdata.mapper.ProductMapper;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 批发商工作台（租户内今日概览 + 基础规模）
 */
@Service
@RequiredArgsConstructor
public class WorkbenchService {

    private final SaleOrderMapper saleOrderMapper;
    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;
    private final ProductMapper productMapper;
    private final UserScopeService userScopeService;

    /**
     * 工作台统计（租户拦截器自动限定本租户）
     */
    public Map<String, Object> stats() {
        UserScope scope = userScopeService.current();
        QueryWrapper<SaleOrder> today = new QueryWrapper<SaleOrder>()
            .select("COUNT(*) AS orderCount",
                "IFNULL(SUM(total_qty),0) AS totalQty",
                "IFNULL(SUM(total_amount),0) AS totalAmount")
            .eq("biz_date", LocalDate.now())
            .ne("status", "voided");
        userScopeService.applyStoreQuery(today, "merchant_id", "store_id", scope);
        Map<String, Object> todayRow = saleOrderMapper.selectMaps(today).get(0);
        Map<String, Object> result = new HashMap<>();
        result.put("todayOrderCount", todayRow.get("orderCount"));
        result.put("todayQty", todayRow.get("totalQty"));
        result.put("todayAmount", new BigDecimal(todayRow.get("totalAmount").toString()));
        // 规模计数同样按范围：全量=全部正常门店/商家；受限=可见门店数/可见商家数
        if (scope.all()) {
            result.put("storeCount", storeMapper.selectCount(
                new LambdaQueryWrapper<Store>().eq(Store::getOrgType, Store.ORG_STORE).eq(Store::getStatus, "0")));
            result.put("merchantCount", merchantMapper.selectCount(
                new LambdaQueryWrapper<Merchant>().eq(Merchant::getStatus, "0")));
        } else {
            LambdaQueryWrapper<Store> storeWrapper = new LambdaQueryWrapper<Store>()
                .eq(Store::getOrgType, Store.ORG_STORE).eq(Store::getStatus, "0");
            userScopeService.applyStoreQuery(storeWrapper, Store::getMerchantId, Store::getId, scope);
            result.put("storeCount", storeMapper.selectCount(storeWrapper));
            LambdaQueryWrapper<Merchant> merchantWrapper = new LambdaQueryWrapper<Merchant>().eq(Merchant::getStatus, "0");
            userScopeService.applyMerchantQuery(merchantWrapper, Merchant::getId, scope);
            result.put("merchantCount", merchantMapper.selectCount(merchantWrapper));
        }
        result.put("productCount", productMapper.selectCount(
            new LambdaQueryWrapper<Product>().eq(Product::getStatus, "0")));
        return result;
    }
}

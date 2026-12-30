package org.dromara.fawrs.org.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 企业仓库管理。仓库复用 store 主键和 user_store_scope，但不属于任何商家。
 */
@Service
@RequiredArgsConstructor
public class WarehouseService {

    private final StoreMapper storeMapper;
    private final UserScopeService userScopeService;

    public TableDataInfo<Store> page(String keyword, String status, PageQuery pageQuery) {
        UserScope scope = userScopeService.current();
        LambdaQueryWrapper<Store> wrapper = new LambdaQueryWrapper<Store>()
            .eq(Store::getOrgType, Store.ORG_WAREHOUSE)
            .and(StringUtils.isNotBlank(keyword), query -> query
                .like(Store::getName, keyword).or().like(Store::getCode, keyword))
            .eq(StringUtils.isNotBlank(status), Store::getStatus, status)
            .orderByDesc(Store::getId);
        userScopeService.applyStoreQuery(wrapper, Store::getMerchantId, Store::getId, scope);
        Page<Store> page = storeMapper.selectPage(pageQuery.build(), wrapper);
        page.getRecords().forEach(store -> store.setPassword(null));
        return TableDataInfo.build(page);
    }

    public Store getById(Long id) {
        Store warehouse = requireWarehouse(id);
        userScopeService.checkStoreVisible(userScopeService.current(), null, id);
        warehouse.setPassword(null);
        return warehouse;
    }

    @Transactional(rollbackFor = Exception.class)
    public void create(Store body) {
        validate(body);
        checkCodeUnique(body.getCode(), null);
        UserScope scope = userScopeService.current();
        Store warehouse = new Store();
        warehouse.setTenantId(LoginHelper.getTenantId());
        warehouse.setOrgType(Store.ORG_WAREHOUSE);
        warehouse.setCode(body.getCode().trim());
        warehouse.setName(body.getName().trim());
        warehouse.setContactName(body.getContactName());
        warehouse.setContactPhone(body.getContactPhone());
        warehouse.setProvince(body.getProvince());
        warehouse.setCity(body.getCity());
        warehouse.setDistrict(body.getDistrict());
        warehouse.setAddress(body.getAddress());
        warehouse.setLng(body.getLng());
        warehouse.setLat(body.getLat());
        warehouse.setMerchantId(null);
        warehouse.setPassword(null);
        warehouse.setAccountSalespersonId(null);
        warehouse.setFailedAttempts(0);
        warehouse.setStatus("0");
        warehouse.setCreateTime(LocalDateTime.now());
        storeMapper.insert(warehouse);
        if (!scope.all()) {
            userScopeService.grantStore(LoginHelper.getUserId(), warehouse.getId());
        }
    }

    public void update(Store body) {
        validate(body);
        Store existing = requireWarehouse(body.getId());
        userScopeService.checkStoreVisible(userScopeService.current(), null, existing.getId());
        checkCodeUnique(body.getCode(), body.getId());
        Store update = new Store();
        update.setId(existing.getId());
        update.setOrgType(Store.ORG_WAREHOUSE);
        update.setCode(body.getCode().trim());
        update.setName(body.getName().trim());
        update.setContactName(body.getContactName());
        update.setContactPhone(body.getContactPhone());
        update.setProvince(body.getProvince());
        update.setCity(body.getCity());
        update.setDistrict(body.getDistrict());
        update.setAddress(body.getAddress());
        update.setLng(body.getLng());
        update.setLat(body.getLat());
        update.setMerchantId(null);
        update.setPassword(null);
        update.setAccountSalespersonId(null);
        update.setUpdateTime(LocalDateTime.now());
        storeMapper.updateById(update);
    }

    public void changeStatus(Long id, String status) {
        if (!"0".equals(status) && !"1".equals(status)) {
            throw new ServiceException("状态值不正确");
        }
        Store existing = requireWarehouse(id);
        userScopeService.checkStoreVisible(userScopeService.current(), null, id);
        Store update = new Store();
        update.setId(existing.getId());
        update.setStatus(status);
        update.setUpdateTime(LocalDateTime.now());
        storeMapper.updateById(update);
    }

    private Store requireWarehouse(Long id) {
        if (id == null) {
            throw new ServiceException("仓库ID不能为空");
        }
        Store warehouse = storeMapper.selectById(id);
        if (warehouse == null || !Store.ORG_WAREHOUSE.equals(warehouse.getOrgType())) {
            throw new ServiceException("仓库不存在");
        }
        return warehouse;
    }

    private void validate(Store body) {
        if (body == null || StringUtils.isBlank(body.getCode()) || StringUtils.isBlank(body.getName())) {
            throw new ServiceException("仓库编码与名称不能为空");
        }
    }

    private void checkCodeUnique(String code, Long excludeId) {
        Long count = TenantHelper.ignore(() -> storeMapper.selectCount(new LambdaQueryWrapper<Store>()
            .eq(Store::getCode, code.trim())
            .ne(excludeId != null, Store::getId, excludeId)));
        if (count != null && count > 0) {
            throw new ServiceException("仓库/门店编码已存在：" + code);
        }
    }
}

package org.dromara.fawrs.org.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.mybatis.core.page.PageQuery;
import org.dromara.common.mybatis.core.page.TableDataInfo;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 门店管理（批发商后台；建店自动生成默认店员）
 */
@Service
@RequiredArgsConstructor
public class StoreService {

    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;
    private final SalespersonMapper salespersonMapper;
    private final UserScopeService userScopeService;

    public TableDataInfo<Store> pageList(Long merchantId, String keyword, String status, PageQuery pageQuery) {
        UserScope scope = userScopeService.current();
        LambdaQueryWrapper<Store> wrapper = new LambdaQueryWrapper<Store>()
            .eq(Store::getOrgType, Store.ORG_STORE)
            .eq(merchantId != null, Store::getMerchantId, merchantId)
            .and(StringUtils.isNotBlank(keyword), w -> w.like(Store::getName, keyword).or().like(Store::getCode, keyword))
            .eq(StringUtils.isNotBlank(status), Store::getStatus, status)
            .orderByDesc(Store::getId);
        userScopeService.applyStoreQuery(wrapper, Store::getMerchantId, Store::getId, scope);
        Page<Store> page = storeMapper.selectPage(pageQuery.build(), wrapper);
        return TableDataInfo.build(page);
    }

    public Store getById(Long id) {
        Store store = storeMapper.selectById(id);
        if (store == null) {
            throw new ServiceException("门店不存在");
        }
        requirePhysicalStore(store);
        userScopeService.checkStoreVisible(userScopeService.current(), store.getMerchantId(), store.getId());
        store.setPassword(null);
        return store;
    }

    @Transactional(rollbackFor = Exception.class)
    public void add(Store store, String rawPassword) {
        validate(store);
        if (StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("初始密码不能为空");
        }
        Merchant merchant = merchantMapper.selectById(store.getMerchantId());
        if (merchant == null || !"0".equals(merchant.getStatus())) {
            throw new ServiceException("所属商家不存在或已停用");
        }
        userScopeService.checkMerchantVisible(userScopeService.current(), store.getMerchantId());
        checkCodeUnique(store.getCode(), null);
        store.setId(null);
        store.setTenantId(merchant.getTenantId());
        store.setOrgType(Store.ORG_STORE);
        store.setAccountSalespersonId(null);
        store.setPassword(BCrypt.hashpw(rawPassword));
        store.setStatus("0");
        store.setFailedAttempts(0);
        store.setCreateTime(LocalDateTime.now());
        storeMapper.insert(store);

        // 自动生成默认店员
        Salesperson staff = new Salesperson();
        staff.setTenantId(store.getTenantId());
        staff.setStoreId(store.getId());
        staff.setName("默认店员");
        staff.setIsDefault("1");
        staff.setStatus("0");
        staff.setFailedAttempts(0);
        staff.setCreateTime(LocalDateTime.now());
        salespersonMapper.insert(staff);
    }

    public void edit(Store store) {
        validate(store);
        Store exist = storeMapper.selectById(store.getId());
        if (exist == null) {
            throw new ServiceException("门店不存在");
        }
        requirePhysicalStore(exist);
        userScopeService.checkStoreVisible(userScopeService.current(), exist.getMerchantId(), exist.getId());
        checkCodeUnique(store.getCode(), store.getId());
        store.setPassword(null);
        store.setOrgType(Store.ORG_STORE);
        store.setAccountSalespersonId(null);
        store.setFailedAttempts(null);
        store.setLockedUntil(null);
        store.setUpdateTime(LocalDateTime.now());
        storeMapper.updateById(store);
    }

    public void changeStatus(Long id, String status) {
        Store exist = storeMapper.selectById(id);
        if (exist == null) {
            throw new ServiceException("门店不存在");
        }
        requirePhysicalStore(exist);
        userScopeService.checkStoreVisible(userScopeService.current(), exist.getMerchantId(), exist.getId());
        Store store = new Store();
        store.setId(id);
        store.setStatus(status);
        store.setUpdateTime(LocalDateTime.now());
        storeMapper.updateById(store);
    }

    public void resetPassword(Long id, String rawPassword) {
        if (StringUtils.isBlank(rawPassword)) {
            throw new ServiceException("新密码不能为空");
        }
        Store exist = storeMapper.selectById(id);
        if (exist == null) {
            throw new ServiceException("门店不存在");
        }
        requirePhysicalStore(exist);
        userScopeService.checkStoreVisible(userScopeService.current(), exist.getMerchantId(), exist.getId());
        Store store = new Store();
        store.setId(id);
        store.setPassword(BCrypt.hashpw(rawPassword));
        store.setFailedAttempts(0);
        store.setLockedUntil(null);
        store.setUpdateTime(LocalDateTime.now());
        storeMapper.updateById(store);
    }

    public void setAccountSalesperson(Long storeId, Long salespersonId) {
        Store exist = storeMapper.selectById(storeId);
        if (exist == null) {
            throw new ServiceException("门店不存在");
        }
        requirePhysicalStore(exist);
        userScopeService.checkStoreVisible(userScopeService.current(), exist.getMerchantId(), exist.getId());
        Salesperson staff = salespersonMapper.selectById(salespersonId);
        if (staff == null || !storeId.equals(staff.getStoreId()) || !"0".equals(staff.getStatus())) {
            throw new ServiceException("领奖归属员工不存在、已停用或不属于该门店");
        }
        Store update = new Store();
        update.setId(storeId);
        update.setAccountSalespersonId(salespersonId);
        update.setUpdateTime(LocalDateTime.now());
        storeMapper.updateById(update);
    }

    private void validate(Store store) {
        if (StringUtils.isBlank(store.getCode()) || StringUtils.isBlank(store.getName())) {
            throw new ServiceException("门店编码与名称不能为空");
        }
        if (store.getMerchantId() == null) {
            throw new ServiceException("必须选择所属商家");
        }
        if (StringUtils.isBlank(store.getProvince()) || StringUtils.isBlank(store.getCity())) {
            throw new ServiceException("省市区必填（用于大屏地图与闪点）");
        }
    }

    private void requirePhysicalStore(Store store) {
        if (Store.ORG_WAREHOUSE.equals(store.getOrgType())) {
            throw new ServiceException("该组织是企业仓库，请在仓储管理中操作");
        }
    }

    private void checkCodeUnique(String code, Long excludeId) {
        // 门店编码全局唯一（门店端凭编码登录，编码即租户定位依据）
        Long count = TenantHelper.ignore(() -> storeMapper.selectCount(new LambdaQueryWrapper<Store>()
            .eq(Store::getCode, code)
            .ne(excludeId != null, Store::getId, excludeId)));
        if (count > 0) {
            throw new ServiceException("门店编码已存在：" + code);
        }
    }
}

package org.dromara.fawrs.notify.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.notify.domain.NotifyPrincipal;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.system.domain.SysUser;
import org.dromara.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotifyDirectoryService {

    private static final int LIMIT = 30;

    private final SysUserMapper userMapper;
    private final SalespersonMapper salespersonMapper;
    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;

    public ResolvedPrincipal resolve(String tenantId, String type, Long id) {
        if (StringUtils.isBlank(tenantId) || id == null || id <= 0) {
            throw new ServiceException("通知主体不完整");
        }
        return TenantHelper.ignore(() -> switch (type) {
            case NotifyPrincipal.SYS_USER -> resolveSysUser(tenantId, id);
            case NotifyPrincipal.SALESPERSON -> resolveSalesperson(tenantId, id);
            case NotifyPrincipal.STORE -> resolveStore(tenantId, id);
            case NotifyPrincipal.MERCHANT -> resolveMerchant(tenantId, id);
            default -> throw new ServiceException("不支持的通知主体类型");
        });
    }

    public List<ResolvedPrincipal> options(String tenantId, String type, String keyword) {
        String kw = StringUtils.trimToNull(keyword);
        return TenantHelper.ignore(() -> {
            List<ResolvedPrincipal> result = new ArrayList<>();
            if (type == null || NotifyPrincipal.SYS_USER.equals(type)) {
                result.addAll(sysUsers(tenantId, kw));
            }
            if (type == null || NotifyPrincipal.SALESPERSON.equals(type)) {
                result.addAll(salespeople(tenantId, kw));
            }
            if (type == null || NotifyPrincipal.STORE.equals(type)) {
                result.addAll(stores(tenantId, kw));
            }
            if (type == null || NotifyPrincipal.MERCHANT.equals(type)) {
                result.addAll(merchants(tenantId, kw));
            }
            return result;
        });
    }

    private ResolvedPrincipal resolveSysUser(String tenantId, Long id) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getTenantId, tenantId)
            .eq(SysUser::getUserId, id)
            .last("limit 1"));
        if (user == null) {
            throw new ServiceException("系统用户不存在或不属于当前企业");
        }
        return new ResolvedPrincipal(NotifyPrincipal.SYS_USER, id,
            StringUtils.defaultIfBlank(user.getNickName(), user.getUserName()),
            user.getPhonenumber(), null, user.getUserName());
    }

    private ResolvedPrincipal resolveSalesperson(String tenantId, Long id) {
        Salesperson staff = salespersonMapper.selectOne(new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getTenantId, tenantId)
            .eq(Salesperson::getId, id)
            .last("limit 1"));
        if (staff == null) {
            throw new ServiceException("店员不存在或不属于当前企业");
        }
        return new ResolvedPrincipal(NotifyPrincipal.SALESPERSON, id, staff.getName(),
            null, staff.getWecomUserid(), staff.getStoreId() == null ? null : "门店 #" + staff.getStoreId());
    }

    private ResolvedPrincipal resolveStore(String tenantId, Long id) {
        Store store = storeMapper.selectOne(new LambdaQueryWrapper<Store>()
            .eq(Store::getTenantId, tenantId)
            .eq(Store::getId, id)
            .last("limit 1"));
        if (store == null) {
            throw new ServiceException("门店不存在或不属于当前企业");
        }
        return new ResolvedPrincipal(NotifyPrincipal.STORE, id, store.getName(),
            store.getContactPhone(), null, store.getCode());
    }

    private ResolvedPrincipal resolveMerchant(String tenantId, Long id) {
        Merchant merchant = merchantMapper.selectOne(new LambdaQueryWrapper<Merchant>()
            .eq(Merchant::getTenantId, tenantId)
            .eq(Merchant::getId, id)
            .last("limit 1"));
        if (merchant == null) {
            throw new ServiceException("商家不存在或不属于当前企业");
        }
        return new ResolvedPrincipal(NotifyPrincipal.MERCHANT, id, merchant.getName(),
            merchant.getPhone(), null, merchant.getCode());
    }

    private List<ResolvedPrincipal> sysUsers(String tenantId, String keyword) {
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<SysUser>()
            .eq(SysUser::getTenantId, tenantId)
            .eq(SysUser::getStatus, "0")
            .and(StringUtils.isNotBlank(keyword), w -> w.like(SysUser::getNickName, keyword)
                .or().like(SysUser::getUserName, keyword)
                .or().like(SysUser::getPhonenumber, keyword))
            .orderByDesc(SysUser::getUserId)
            .last("limit " + LIMIT);
        return userMapper.selectList(query).stream()
            .map(user -> new ResolvedPrincipal(NotifyPrincipal.SYS_USER, user.getUserId(),
                StringUtils.defaultIfBlank(user.getNickName(), user.getUserName()),
                user.getPhonenumber(), null, user.getUserName()))
            .toList();
    }

    private List<ResolvedPrincipal> salespeople(String tenantId, String keyword) {
        LambdaQueryWrapper<Salesperson> query = new LambdaQueryWrapper<Salesperson>()
            .eq(Salesperson::getTenantId, tenantId)
            .eq(Salesperson::getStatus, "0")
            .like(StringUtils.isNotBlank(keyword), Salesperson::getName, keyword)
            .orderByDesc(Salesperson::getId)
            .last("limit " + LIMIT);
        return salespersonMapper.selectList(query).stream()
            .map(staff -> new ResolvedPrincipal(NotifyPrincipal.SALESPERSON, staff.getId(),
                staff.getName(), null, staff.getWecomUserid(),
                staff.getStoreId() == null ? null : "门店 #" + staff.getStoreId()))
            .toList();
    }

    private List<ResolvedPrincipal> stores(String tenantId, String keyword) {
        LambdaQueryWrapper<Store> query = new LambdaQueryWrapper<Store>()
            .eq(Store::getTenantId, tenantId)
            .eq(Store::getStatus, "0")
            .and(StringUtils.isNotBlank(keyword), w -> w.like(Store::getName, keyword)
                .or().like(Store::getCode, keyword)
                .or().like(Store::getContactPhone, keyword))
            .orderByDesc(Store::getId)
            .last("limit " + LIMIT);
        return storeMapper.selectList(query).stream()
            .map(store -> new ResolvedPrincipal(NotifyPrincipal.STORE, store.getId(), store.getName(),
                store.getContactPhone(), null, store.getCode()))
            .toList();
    }

    private List<ResolvedPrincipal> merchants(String tenantId, String keyword) {
        LambdaQueryWrapper<Merchant> query = new LambdaQueryWrapper<Merchant>()
            .eq(Merchant::getTenantId, tenantId)
            .eq(Merchant::getStatus, "0")
            .and(StringUtils.isNotBlank(keyword), w -> w.like(Merchant::getName, keyword)
                .or().like(Merchant::getCode, keyword)
                .or().like(Merchant::getPhone, keyword))
            .orderByDesc(Merchant::getId)
            .last("limit " + LIMIT);
        return merchantMapper.selectList(query).stream()
            .map(merchant -> new ResolvedPrincipal(NotifyPrincipal.MERCHANT, merchant.getId(),
                merchant.getName(), merchant.getPhone(), null, merchant.getCode()))
            .toList();
    }

    public record ResolvedPrincipal(String type, Long id, String name, String phone,
                                    String wecomUserid, String subtitle) {
    }
}

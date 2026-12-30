package org.dromara.fawrs.sales.service;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.identity.StoreIdentities;
import org.dromara.fawrs.identity.StoreLoginUser;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.WarehouseAccessService;
import org.springframework.stereotype.Service;

/** 统一解析商家代报、店长默认和店员本人三种领奖归属。 */
@Service
@RequiredArgsConstructor
public class SaleReportContextResolver {

    public static final String IDENTITY_ADMIN = "admin";
    public static final String SOURCE_SELF = "SELF";
    public static final String SOURCE_STORE_DEFAULT = "STORE_DEFAULT";
    public static final String SOURCE_SELECTED = "SELECTED";

    private final StoreMapper storeMapper;
    private final SalespersonMapper salespersonMapper;
    private final WarehouseAccessService warehouseAccess;

    public SaleReportContext resolve(StoreLoginUser user, Long requestedStoreId,
                                     Long requestedClaimSalespersonId) {
        Long storeId = StoreIdentities.MERCHANT.equals(user.getIdentity())
            || StoreIdentities.EMPLOYEE.equals(user.getIdentity())
            || IDENTITY_ADMIN.equals(user.getIdentity())
            ? requestedStoreId : user.getStoreId();
        if (storeId == null) {
            throw new ServiceException(StoreIdentities.EMPLOYEE.equals(user.getIdentity())
                ? "请选择发货仓库" : "请先选择报销售门店");
        }
        Store store = storeMapper.selectById(storeId);
        if (store == null || !StringUtils.equals(store.getTenantId(), user.getTenantId())) {
            throw new ServiceException("门店不存在", 404);
        }
        if (StoreIdentities.EMPLOYEE.equals(user.getIdentity())) {
            if (!Store.ORG_WAREHOUSE.equals(store.getOrgType())) {
                throw new ServiceException("该组织不是企业仓库");
            }
            warehouseAccess.requireWarehouse(user, store.getId());
            return new SaleReportContext(store, null, null);
        }
        if (Store.ORG_WAREHOUSE.equals(store.getOrgType())) {
            throw new ServiceException("企业仓库仅支持企业员工扫码发货", 403);
        }
        if (StoreIdentities.MERCHANT.equals(user.getIdentity())
            && !java.util.Objects.equals(store.getMerchantId(), user.getMerchantId())) {
            throw new ServiceException("无权为其他商家的门店报销售", 403);
        }
        if (!"0".equals(store.getStatus())) {
            throw new ServiceException("门店已停用，无法报销售");
        }

        Long ownerId = null;
        String source = null;
        boolean explicit = false;
        if (StoreIdentities.STAFF.equals(user.getIdentity())) {
            ownerId = user.getSalespersonId();
            source = SOURCE_SELF;
            explicit = true;
        } else if (StoreIdentities.STORE.equals(user.getIdentity())) {
            if (requestedClaimSalespersonId != null) {
                ownerId = requestedClaimSalespersonId;
                source = SOURCE_SELECTED;
                explicit = true;
            } else if (store.getAccountSalespersonId() != null) {
                ownerId = store.getAccountSalespersonId();
                source = SOURCE_STORE_DEFAULT;
            }
        } else if ((StoreIdentities.MERCHANT.equals(user.getIdentity())
            || IDENTITY_ADMIN.equals(user.getIdentity()))
            && requestedClaimSalespersonId != null) {
            ownerId = requestedClaimSalespersonId;
            source = SOURCE_SELECTED;
            explicit = true;
        }

        Salesperson owner = null;
        if (ownerId != null) {
            Salesperson candidate = salespersonMapper.selectById(ownerId);
            boolean valid = candidate != null
                && StringUtils.equals(candidate.getTenantId(), user.getTenantId())
                && java.util.Objects.equals(candidate.getStoreId(), store.getId())
                && "0".equals(candidate.getStatus());
            if (valid) {
                owner = candidate;
            } else if (explicit || SOURCE_SELF.equals(source)) {
                throw new ServiceException("领奖归属员工不存在、已停用或不属于本门店");
            } else {
                source = null;
            }
        }
        return new SaleReportContext(store, owner, owner == null ? null : source);
    }
}

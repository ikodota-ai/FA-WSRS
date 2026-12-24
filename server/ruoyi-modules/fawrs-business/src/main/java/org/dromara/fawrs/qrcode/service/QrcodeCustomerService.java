package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 企微顾客稳定身份与单码关系。
 */
@Service
@RequiredArgsConstructor
public class QrcodeCustomerService {

    private final QrcodeWeworkCustomerMapper customerMapper;
    private final QrcodeWeworkBindMapper bindMapper;

    public QrcodeWeworkCustomer ensureCustomer(String tenantId, String externalUserid,
                                               String contactUserid, String source) {
        if (StringUtils.isBlank(tenantId) || StringUtils.isBlank(externalUserid)) {
            throw new ServiceException("企微顾客身份不能为空");
        }
        String hash = DigestUtil.sha256Hex(externalUserid);
        return TenantHelper.dynamic(tenantId, () -> {
            LocalDateTime now = LocalDateTime.now();
            QrcodeWeworkCustomer customer = findByHashInTenant(tenantId, hash);
            if (customer == null) {
                customer = new QrcodeWeworkCustomer();
                customer.setTenantId(tenantId);
                customer.setExternalUserid(externalUserid);
                customer.setExternalUseridHash(hash);
                customer.setContactUserid(contactUserid);
                customer.setRelationStatus("ADDED");
                customer.setFirstBindTime(now);
                customer.setLastSeenTime(now);
                customer.setCreateTime(now);
                customer.setUpdateTime(now);
                try {
                    customerMapper.insert(customer);
                } catch (DuplicateKeyException ex) {
                    customer = findByHashInTenant(tenantId, hash);
                    if (customer == null) {
                        throw ex;
                    }
                }
            }
            if (customer.getId() != null) {
                LambdaUpdateWrapper<QrcodeWeworkCustomer> update = new LambdaUpdateWrapper<>();
                update.eq(QrcodeWeworkCustomer::getId, customer.getId())
                    .set(QrcodeWeworkCustomer::getLastSeenTime, now)
                    .set(QrcodeWeworkCustomer::getUpdateTime, now);
                if (StringUtils.isNotBlank(contactUserid)) {
                    update.set(QrcodeWeworkCustomer::getContactUserid, contactUserid);
                }
                customerMapper.update(null, update);
                customer.setLastSeenTime(now);
                customer.setUpdateTime(now);
                if (StringUtils.isNotBlank(contactUserid)) {
                    customer.setContactUserid(contactUserid);
                }
            }
            return customer;
        });
    }

    public QrcodeWeworkCustomer findByHash(String tenantId, String externalUseridHash) {
        if (StringUtils.isBlank(tenantId) || StringUtils.isBlank(externalUseridHash)) {
            return null;
        }
        return TenantHelper.dynamic(tenantId, () -> findByHashInTenant(tenantId, externalUseridHash));
    }

    public QrcodeWeworkBind attach(QrcodeUniqueCode code, QrcodeWeworkCustomer customer,
                                   Long intentId, String source) {
        if (code == null || code.getId() == null || customer == null || customer.getId() == null) {
            throw new ServiceException("溯源码与顾客身份不能为空");
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            LocalDateTime now = LocalDateTime.now();
            QrcodeWeworkBind existing = bindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getCodeId, code.getId())
                .eq(QrcodeWeworkBind::getCustomerId, customer.getId())
                .orderByDesc(QrcodeWeworkBind::getId)
                .last("limit 1"));
            if (existing != null) {
                bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
                    .eq(QrcodeWeworkBind::getId, existing.getId())
                    .set(QrcodeWeworkBind::getLastSeenTime, now));
                existing.setLastSeenTime(now);
                return existing;
            }

            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setIntentId(intentId);
            bind.setCustomerId(customer.getId());
            bind.setTenantId(code.getTenantId());
            bind.setCodeId(code.getId());
            bind.setUniqueValue(code.getUniqueValue());
            bind.setExternalUserid(customer.getExternalUserid());
            bind.setExternalUseridHash(customer.getExternalUseridHash());
            bind.setBindSource(StringUtils.defaultIfBlank(source, "OAUTH_EXISTING"));
            bind.setVerified("1");
            bind.setContactUserid(customer.getContactUserid());
            bind.setCreateTime(now);
            bind.setLastSeenTime(now);
            bindMapper.insert(bind);
            return bind;
        });
    }

    private QrcodeWeworkCustomer findByHashInTenant(String tenantId, String hash) {
        return customerMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkCustomer>()
            .eq(QrcodeWeworkCustomer::getTenantId, tenantId)
            .eq(QrcodeWeworkCustomer::getExternalUseridHash, hash)
            .last("limit 1"));
    }
}

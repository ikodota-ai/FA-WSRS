package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class QrcodeStaffWecomService {

    private final SalespersonMapper salespersonMapper;
    private final StoreMapper storeMapper;
    private final TenantWeworkConfigService configService;
    private final WeworkApiClient weworkApiClient;
    private final QrcodeCustomerService customerService;
    private final QrcodeWeworkCustomerMapper customerMapper;

    public StaffCheckResult check(QrcodeUniqueCode code, QrcodeActivity activity, String externalUserid) {
        if (activity == null || !"1".equals(activity.getWecomStaffCheck())) {
            return QrcodeStaffWecomPolicy.evaluate(activity, code, null, externalUserid, null);
        }
        if (code == null) {
            return QrcodeStaffWecomPolicy.evaluate(activity, code, null, externalUserid, null);
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            Store reportStore = code.getReportStoreId() == null ? null
                : storeMapper.selectById(code.getReportStoreId());
            if (reportStore != null && Store.ORG_WAREHOUSE.equals(reportStore.getOrgType())) {
                return checkWarehouse(code, activity, externalUserid);
            }
            Salesperson staff = code.getClaimSalespersonId() == null ? null
                : salespersonMapper.selectById(code.getClaimSalespersonId());
            if (staff == null || !StringUtils.equals(staff.getTenantId(), code.getTenantId())
                || !"0".equals(staff.getStatus())) {
                staff = null;
            }
            StaffCheckResult precheck = QrcodeStaffWecomPolicy.evaluate(
                activity, code, staff, externalUserid, null);
            if (!precheck.passed() && !"IDENTITY_ERROR".equals(precheck.result())) {
                return precheck;
            }

            TenantWeworkConfig config = configService.getByTenant(code.getTenantId());
            if (config == null) {
                return new StaffCheckResult(false, "IDENTITY_ERROR",
                    "企业微信客户联系尚未配置，请联系门店处理", staff);
            }
            WeworkExternalContact contact;
            try {
                contact = weworkApiClient.getExternalContact(config, externalUserid);
            } catch (Exception e) {
                log.warn("[活码领奖] 企微员工关系核验失败 tenant={} codeId={}",
                    code.getTenantId(), code.getId());
                return new StaffCheckResult(false, "IDENTITY_ERROR",
                    "暂时无法核验企业微信关系，请稍后重试", staff);
            }
            saveUnionid(code, staff, externalUserid, config, contact);
            return QrcodeStaffWecomPolicy.evaluate(activity, code, staff, externalUserid, contact);
        });
    }

    private StaffCheckResult checkWarehouse(QrcodeUniqueCode code, QrcodeActivity activity,
                                            String externalUserid) {
        TenantWeworkConfig config = configService.getByTenant(code.getTenantId());
        String configuredUserids = config == null ? null : config.getContactUserids();
        StaffCheckResult precheck = QrcodeStaffWecomPolicy.evaluateWarehouse(
            activity, configuredUserids, externalUserid, null);
        if (!precheck.passed() && !"IDENTITY_ERROR".equals(precheck.result())) {
            return precheck;
        }
        WeworkExternalContact contact;
        try {
            contact = weworkApiClient.getExternalContact(config, externalUserid);
        } catch (Exception exception) {
            log.warn("[活码领奖] 仓库企微关系核验失败 tenant={} codeId={}",
                code.getTenantId(), code.getId());
            return new StaffCheckResult(false, "IDENTITY_ERROR",
                "暂时无法核验企业微信关系，请稍后重试", null);
        }
        saveUnionid(code, null, externalUserid, config, contact);
        return QrcodeStaffWecomPolicy.evaluateWarehouse(
            activity, configuredUserids, externalUserid, contact);
    }

    public Salesperson owner(QrcodeUniqueCode code) {
        if (code == null || code.getClaimSalespersonId() == null) {
            return null;
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            Salesperson staff = salespersonMapper.selectById(code.getClaimSalespersonId());
            if (staff == null || !StringUtils.equals(staff.getTenantId(), code.getTenantId())
                || !"0".equals(staff.getStatus())) {
                return null;
            }
            return staff;
        });
    }

    private void saveUnionid(QrcodeUniqueCode code, Salesperson staff, String externalUserid,
                             TenantWeworkConfig config, WeworkExternalContact contact) {
        if (contact == null || StringUtils.isBlank(contact.unionid())) {
            return;
        }
        QrcodeWeworkCustomer customer = customerService.ensureCustomer(code.getTenantId(),
            externalUserid, staff == null ? null : staff.getWecomUserid(), "STAFF_FOLLOW_CHECK");
        String unionid = contact.unionid().trim();
        customerMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkCustomer>()
            .eq(QrcodeWeworkCustomer::getId, customer.getId())
            .set(QrcodeWeworkCustomer::getUnionidEnc, configService.encryptOpenid(unionid))
            .set(QrcodeWeworkCustomer::getUnionidHash, DigestUtil.sha256Hex(unionid))
            .set(QrcodeWeworkCustomer::getUnionidAppid,
                StringUtils.trimToNull(config.getOpenPlatformAppid()))
            .set(QrcodeWeworkCustomer::getUnionidFetchTime, LocalDateTime.now())
            .set(QrcodeWeworkCustomer::getUpdateTime, LocalDateTime.now()));
    }
}

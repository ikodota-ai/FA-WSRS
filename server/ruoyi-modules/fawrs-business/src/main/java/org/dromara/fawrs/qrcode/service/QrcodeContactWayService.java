package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.json.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.qrcode.domain.QrcodeAddIntent;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.QrcodeAddIntentMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

@Service
@RequiredArgsConstructor
public class QrcodeContactWayService {

    public static final int INTENT_HOURS = 24;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final QrcodeAddIntentMapper intentMapper;
    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeCustomerService customerService;
    private final TenantWeworkConfigService configService;
    private final WeworkApiClient weworkApiClient;
    private final SalespersonMapper salespersonMapper;

    public record ContactQr(Long intentId, String qrUrl, LocalDateTime expireAt) {
    }

    public record BindOutcome(QrcodeWeworkBind bind, boolean newlyBound) {
    }

    public ContactQr createOrReuse(QrcodeUniqueCode code) {
        return createOrReuse(code, null);
    }

    public ContactQr createOrReuse(QrcodeUniqueCode code, Long claimSalespersonId) {
        return TenantHelper.dynamic(code.getTenantId(), () -> {
            TenantWeworkConfig config = configService.getByTenant(code.getTenantId());
            Salesperson claimOwner = null;
            if (claimSalespersonId != null) {
                claimOwner = salespersonMapper.selectById(claimSalespersonId);
                if (claimOwner == null
                    || !StringUtils.equals(claimOwner.getTenantId(), code.getTenantId())
                    || (code.getReportStoreId() != null
                        && !code.getReportStoreId().equals(claimOwner.getStoreId()))
                    || !"0".equals(claimOwner.getStatus())
                    || StringUtils.isBlank(claimOwner.getWecomUserid())) {
                    throw new ServiceException("领奖归属员工尚未配置可用的企业微信成员");
                }
            }
            ensureContactChannelReady(configService, config, claimOwner);
            LocalDateTime now = LocalDateTime.now();
            LambdaQueryWrapper<QrcodeAddIntent> existingQuery = new LambdaQueryWrapper<QrcodeAddIntent>()
                .eq(QrcodeAddIntent::getTenantId, code.getTenantId())
                .eq(QrcodeAddIntent::getCodeId, code.getId())
                .eq(QrcodeAddIntent::getStatus, QrcodeAddIntent.STATUS_CREATED)
                .gt(QrcodeAddIntent::getExpireTime, now)
                .isNotNull(QrcodeAddIntent::getQrUrl)
                .orderByDesc(QrcodeAddIntent::getId)
                .last("limit 1");
            if (claimSalespersonId == null) {
                existingQuery.isNull(QrcodeAddIntent::getClaimSalespersonId);
            } else {
                existingQuery.eq(QrcodeAddIntent::getClaimSalespersonId, claimSalespersonId);
            }
            QrcodeAddIntent existing = intentMapper.selectOne(existingQuery);
            if (existing != null) {
                return new ContactQr(existing.getId(), existing.getQrUrl(), existing.getExpireTime());
            }

            byte[] randomBytes = new byte[32];
            RANDOM.nextBytes(randomBytes);
            String state = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
            LocalDateTime expireAt = now.plusHours(INTENT_HOURS);
            QrcodeAddIntent intent = new QrcodeAddIntent();
            intent.setTenantId(code.getTenantId());
            intent.setCodeId(code.getId());
            intent.setCycleId(code.getCurrentCycleId());
            intent.setClaimSalespersonId(claimSalespersonId);
            intent.setUniqueValue(code.getUniqueValue());
            intent.setStateHash(DigestUtil.sha256Hex(state));
            intent.setStatus(QrcodeAddIntent.STATUS_CREATED);
            intent.setExpireTime(expireAt);
            intent.setCreateTime(now);
            intentMapper.insert(intent);
            try {
                List<String> userIds = claimOwner == null
                    ? List.of(config.getContactUserids().split("[,，]"))
                    : List.of(claimOwner.getWecomUserid());
                JSONObject result = weworkApiClient.addContactWay(config, state, userIds);
                intent.setConfigId(result.getStr("config_id"));
                intent.setQrUrl(result.getStr("qr_code"));
                if (StringUtils.isBlank(intent.getQrUrl())) {
                    throw new ServiceException("企业微信未返回可用的联系我二维码");
                }
                intentMapper.updateById(intent);
                return new ContactQr(intent.getId(), intent.getQrUrl(), expireAt);
            } catch (RuntimeException ex) {
                intentMapper.deleteById(intent.getId());
                throw ex;
            }
        });
    }

    static void ensureContactChannelReady(TenantWeworkConfigService configService,
                                          TenantWeworkConfig config,
                                          Salesperson claimOwner) {
        if (!configService.msgReady(config)) {
            throw new ServiceException("企业微信基础应用或回调配置尚未完整");
        }
        if (claimOwner == null && StringUtils.isBlank(config.getContactUserids())) {
            throw new ServiceException("未配置全局接待成员，请选择企微成员");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public BindOutcome bindByState(String tenantId, String state, String externalUserid) {
        return TenantHelper.dynamic(tenantId, () -> {
            if (StringUtils.isBlank(state) || StringUtils.isBlank(externalUserid)) {
                return null;
            }
            String stateHash = DigestUtil.sha256Hex(state);
            QrcodeAddIntent intent = intentMapper.selectOne(new LambdaQueryWrapper<QrcodeAddIntent>()
                .eq(QrcodeAddIntent::getTenantId, tenantId)
                .eq(QrcodeAddIntent::getStateHash, stateHash)
                .last("limit 1"));
            if (intent == null) {
                return null;
            }
            QrcodeWeworkBind existing = bindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getIntentId, intent.getId())
                .last("limit 1"));
            if (QrcodeAddIntent.STATUS_ADDED.equals(intent.getStatus()) || existing != null) {
                return existing == null ? null : new BindOutcome(existing, false);
            }
            if (!QrcodeAddIntent.STATUS_CREATED.equals(intent.getStatus())
                || intent.getExpireTime() == null || !intent.getExpireTime().isAfter(LocalDateTime.now())) {
                intent.setStatus(QrcodeAddIntent.STATUS_EXPIRED);
                intentMapper.updateById(intent);
                return null;
            }

            LocalDateTime now = LocalDateTime.now();
            String contactUserid = null;
            if (intent.getClaimSalespersonId() != null) {
                Salesperson owner = salespersonMapper.selectById(intent.getClaimSalespersonId());
                if (owner != null && StringUtils.equals(owner.getTenantId(), tenantId)) {
                    contactUserid = owner.getWecomUserid();
                }
            }
            QrcodeWeworkCustomer customer = customerService.ensureCustomer(
                tenantId, externalUserid, contactUserid, "ADD_EVENT");
            QrcodeWeworkBind bind = new QrcodeWeworkBind();
            bind.setIntentId(intent.getId());
            bind.setCustomerId(customer.getId());
            bind.setTenantId(tenantId);
            bind.setCodeId(intent.getCodeId());
            bind.setUniqueValue(intent.getUniqueValue());
            bind.setExternalUserid(externalUserid);
            bind.setExternalUseridHash(DigestUtil.sha256Hex(externalUserid));
            bind.setBindSource("ADD_EVENT");
            bind.setVerified("1");
            bind.setContactUserid(StringUtils.defaultIfBlank(contactUserid, customer.getContactUserid()));
            bind.setCreateTime(now);
            bind.setLastSeenTime(now);
            bindMapper.insert(bind);

            intent.setStatus(QrcodeAddIntent.STATUS_ADDED);
            intent.setExternalUserid(externalUserid);
            intent.setAddedTime(now);
            intentMapper.updateById(intent);
            return new BindOutcome(bind, true);
        });
    }
}

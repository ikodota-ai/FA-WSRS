package org.dromara.fawrs.qrcode.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeTransferAuth;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.mapper.QrcodeTransferAuthMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class QrcodeTransferAuthService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_UNKNOWN = "UNKNOWN";
    public static final String STATUS_FAILED = "FAILED";

    private static final DateTimeFormatter OUT_NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final QrcodeTransferAuthMapper authMapper;
    private final TenantWeworkConfigService configService;

    public Optional<QrcodeTransferAuth> findValid(String tenantId, String mchId, String appid,
                                                  String userHash, String sceneId) {
        if (StringUtils.isAnyBlank(tenantId, mchId, appid, userHash)) {
            return Optional.empty();
        }
        return TenantHelper.ignore(() -> {
            LocalDateTime now = LocalDateTime.now();
            QrcodeTransferAuth auth = authMapper.selectOne(new LambdaQueryWrapper<QrcodeTransferAuth>()
                .eq(QrcodeTransferAuth::getTenantId, tenantId)
                .eq(QrcodeTransferAuth::getMchId, mchId)
                .eq(QrcodeTransferAuth::getAppid, appid)
                .eq(QrcodeTransferAuth::getExternalUseridHash, userHash)
                .eq(StringUtils.isNotBlank(sceneId), QrcodeTransferAuth::getSceneId, sceneId)
                .isNull(StringUtils.isBlank(sceneId), QrcodeTransferAuth::getSceneId)
                .eq(QrcodeTransferAuth::getChannelStatus, QrcodeTransferAuth.STATUS_AUTHORIZED)
                .and(wrapper -> wrapper.isNull(QrcodeTransferAuth::getExpireTime)
                    .or().gt(QrcodeTransferAuth::getExpireTime, now))
                .orderByDesc(QrcodeTransferAuth::getId)
                .last("limit 1"));
            return Optional.ofNullable(auth);
        });
    }

    public Optional<QrcodeTransferAuth> findRelated(QrcodePaymentOrder order) {
        if (order == null || StringUtils.isBlank(order.getAuthorizationId())) {
            return Optional.empty();
        }
        String reference = order.getAuthorizationId();
        QrcodeTransferAuth auth = TenantHelper.ignore(() -> authMapper.selectOne(
            new LambdaQueryWrapper<QrcodeTransferAuth>()
            .and(wrapper -> wrapper.eq(QrcodeTransferAuth::getOutAuthorizationNo, reference)
                .or().eq(QrcodeTransferAuth::getAuthorizationId, reference))
            .orderByDesc(QrcodeTransferAuth::getId)
            .last("limit 1")));
        return Optional.ofNullable(auth);
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodeTransferAuth beginOrReuse(QrcodePaymentOrder order) {
        if (order == null || StringUtils.isAnyBlank(order.getTenantId(), order.getMchId(),
            order.getAppid(), order.getUserHash())) {
            throw new IllegalArgumentException("免确认授权缺少支付单身份或商户信息");
        }
        TenantWeworkConfig config = configService.getByTenant(order.getTenantId());
        String sceneId = config == null ? null : config.getTransferSceneId();
        Optional<QrcodeTransferAuth> valid = findValid(order.getTenantId(), order.getMchId(),
            order.getAppid(), order.getUserHash(), sceneId);
        if (valid.isPresent()) {
            return valid.get();
        }
        return TenantHelper.ignore(() -> {
            LocalDateTime now = LocalDateTime.now();
            QrcodeTransferAuth auth = new QrcodeTransferAuth();
            auth.setTenantId(order.getTenantId());
            auth.setCustomerId(order.getCustomerId());
            auth.setExternalUseridHash(order.getUserHash());
            auth.setMchId(order.getMchId());
            auth.setAppid(order.getAppid());
            auth.setSceneId(sceneId);
            auth.setOutAuthorizationNo("TMP" + UUID.randomUUID().toString().replace("-", ""));
            auth.setChannelStatus(STATUS_PENDING);
            auth.setRequestTime(now);
            auth.setCreateTime(now);
            auth.setUpdateTime(now);
            authMapper.insert(auth);

            String outAuthorizationNo = "AUTH" + now.format(OUT_NO_DATE)
                + String.format("%010d", auth.getId());
            authMapper.update(null, new LambdaUpdateWrapper<QrcodeTransferAuth>()
                .eq(QrcodeTransferAuth::getId, auth.getId())
                .set(QrcodeTransferAuth::getOutAuthorizationNo, outAuthorizationNo)
                .set(QrcodeTransferAuth::getUpdateTime, LocalDateTime.now()));
            auth.setOutAuthorizationNo(outAuthorizationNo);
            return auth;
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public void applyAuthorizationResult(String outAuthorizationNo, RedpackResult result) {
        if (StringUtils.isBlank(outAuthorizationNo) || result == null) {
            return;
        }
        TenantHelper.ignore(() -> {
            QrcodeTransferAuth auth = authMapper.selectOne(new LambdaQueryWrapper<QrcodeTransferAuth>()
                .eq(QrcodeTransferAuth::getOutAuthorizationNo, outAuthorizationNo)
                .last("limit 1"));
            if (auth == null) {
                return null;
            }
            if (QrcodeTransferAuth.STATUS_AUTHORIZED.equals(auth.getChannelStatus())
                && result.status() != RedpackStatus.SUCCESS) {
                return null;
            }

            LocalDateTime now = LocalDateTime.now();
            LambdaUpdateWrapper<QrcodeTransferAuth> update = new LambdaUpdateWrapper<QrcodeTransferAuth>()
                .eq(QrcodeTransferAuth::getId, auth.getId())
                .set(QrcodeTransferAuth::getUpdateTime, now);
            if (result.status() == RedpackStatus.SUCCESS) {
                update.set(QrcodeTransferAuth::getChannelStatus, QrcodeTransferAuth.STATUS_AUTHORIZED)
                    .set(QrcodeTransferAuth::getSuccessTime, now)
                    .set(StringUtils.isNotBlank(result.authorizationId()),
                        QrcodeTransferAuth::getAuthorizationId,
                        StrUtil.maxLength(result.authorizationId(), 128));
            } else if (result.status() == RedpackStatus.PENDING) {
                update.set(QrcodeTransferAuth::getChannelStatus, status(result, STATUS_PENDING));
            } else if (result.status() == RedpackStatus.FAILED) {
                update.set(QrcodeTransferAuth::getChannelStatus, status(result, STATUS_FAILED));
            } else {
                update.set(QrcodeTransferAuth::getChannelStatus, status(result, STATUS_UNKNOWN));
            }
            authMapper.update(null, update);
            return null;
        });
    }

    private String status(RedpackResult result, String defaultStatus) {
        return StrUtil.maxLength(StringUtils.blankToDefault(result.channelStatus(),
            StringUtils.blankToDefault(result.failCode(), defaultStatus)), 40);
    }
}

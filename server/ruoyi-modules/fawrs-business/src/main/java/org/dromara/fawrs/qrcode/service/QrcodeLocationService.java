package org.dromara.fawrs.qrcode.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodeLocationRecord;
import org.dromara.fawrs.qrcode.domain.QrcodeScanLog;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.dto.QrcodeLocationReportBody;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeLocationRecordMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeScanLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class QrcodeLocationService {

    public static final int FRESH_MINUTES = 30;
    public static final int RETENTION_DAYS = 180;
    private static final Set<String> STATUSES = Set.of(
        QrcodeLocationRecord.STATUS_AUTHORIZED,
        QrcodeLocationRecord.STATUS_DENIED,
        QrcodeLocationRecord.STATUS_TIMEOUT,
        QrcodeLocationRecord.STATUS_UNSUPPORTED
    );

    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodeClaimTicketService ticketService;
    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeScanLogMapper scanLogMapper;
    private final QrcodeLocationRecordMapper locationMapper;
    private final QrcodeSignService signService;
    private final QrcodeLocationRateLimiter rateLimiter;

    public void report(QrcodeLocationReportBody body, String ip, String userAgent) {
        if (body == null || StringUtils.isAnyBlank(body.c(), body.s())) {
            throw new ServiceException("溯源码参数不完整");
        }
        QrcodeUniqueCode code = TenantHelper.ignore(() -> codeMapper.selectOne(
            new LambdaQueryWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getUniqueValue, body.c())
                .last("limit 1")));
        if (code == null || !signService.verify(code.getTenantId(), body.c(), code.getActivityId(), body.s())) {
            throw new ServiceException("溯源码签名无效");
        }
        rateLimiter.check(code.getId(), ip);
        validateBody(body);

        TenantHelper.dynamic(code.getTenantId(), () -> {
            QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
            String policy = activity == null
                ? QrcodeActivity.LOCATION_BEST_EFFORT : activity.locationPolicyOrDefault();
            if (QrcodeActivity.LOCATION_DISABLED.equals(policy)) {
                throw new ServiceException("该活动未开启顾客定位");
            }
            if (QrcodeActivity.LOCATION_REQUIRED.equals(policy) && StringUtils.isBlank(body.token())) {
                throw new ServiceException("请从最新的企业微信领取链接进入后再授权定位");
            }
            QrcodeWeworkBind bind = resolveBind(code, body);
            QrcodeScanLog scan = latestClaimScan(code.getId(), bind == null ? null : bind.getCustomerId());
            LocalDateTime now = LocalDateTime.now();

            QrcodeLocationRecord row = new QrcodeLocationRecord();
            row.setTenantId(code.getTenantId());
            row.setCodeId(code.getId());
            row.setCycleId(code.getCurrentCycleId());
            row.setActivityId(code.getActivityId());
            if (bind != null) {
                row.setBindId(bind.getId());
                row.setCustomerId(bind.getCustomerId());
            }
            if (scan != null) {
                row.setScanLogId(scan.getId());
            }
            row.setPurpose("CLAIM");
            row.setStatus(body.status());
            if (QrcodeLocationRecord.STATUS_AUTHORIZED.equals(body.status())) {
                row.setLatitude(round(body.latitude()));
                row.setLongitude(round(body.longitude()));
                row.setAccuracyM(body.accuracy());
                row.setLocationTime(now);
            }
            row.setIp(truncate(ip, 64));
            row.setUserAgent(truncate(userAgent, 500));
            row.setFailReason(truncate(body.failReason(), 500));
            row.setCreateTime(now);
            locationMapper.insert(row);
            return null;
        });
    }

    public void assertClaimAllowed(QrcodeActivity activity, QrcodeUniqueCode code, QrcodeCodeCycle cycle,
                                   Long bindId, LocalDateTime now) {
        String policy = activity == null
            ? QrcodeActivity.LOCATION_BEST_EFFORT : activity.locationPolicyOrDefault();
        if (!QrcodeActivity.LOCATION_REQUIRED.equals(policy)) {
            return;
        }
        if (code == null || cycle == null) {
            throw new ServiceException("当前缺少有效的领取凭证，暂时无法校验定位，请从最新领取链接进入");
        }
        if (!hasRecentSuccess(code.getTenantId(), code.getId(), cycle.getId(), bindId, now)) {
            throw new ServiceException("请先允许获取定位；定位授权成功后才能领取，如已拒绝请点击重新授权");
        }
    }

    public boolean hasRecentSuccess(String tenantId, Long codeId, Long cycleId, Long bindId,
                                    LocalDateTime now) {
        if (StringUtils.isBlank(tenantId) || codeId == null || cycleId == null || bindId == null) {
            return false;
        }
        QrcodeLocationRecord latest = locationMapper.selectLatestAuthorized(
            tenantId, codeId, cycleId, bindId, now.minusMinutes(FRESH_MINUTES));
        return latest != null;
    }

    public int purgeExpired(LocalDateTime cutoff) {
        return locationMapper.delete(new LambdaQueryWrapper<QrcodeLocationRecord>()
            .lt(QrcodeLocationRecord::getCreateTime, cutoff));
    }

    private QrcodeWeworkBind resolveBind(QrcodeUniqueCode code, QrcodeLocationReportBody body) {
        if (StringUtils.isNotBlank(body.token())) {
            QrcodeClaimTicket ticket = ticketService.parse(body.token());
            if (!code.getId().equals(ticket.codeId())) {
                throw new ServiceException("领取凭证与溯源码不匹配");
            }
            return bindMapper.selectById(ticket.bindId());
        }
        if (StringUtils.isBlank(body.uid())) {
            return null;
        }
        return bindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
            .eq(QrcodeWeworkBind::getCodeId, code.getId())
            .eq(QrcodeWeworkBind::getExternalUserid, body.uid())
            .orderByDesc(QrcodeWeworkBind::getId)
            .last("limit 1"));
    }

    private QrcodeScanLog latestClaimScan(Long codeId, Long customerId) {
        LambdaQueryWrapper<QrcodeScanLog> query = new LambdaQueryWrapper<QrcodeScanLog>()
            .eq(QrcodeScanLog::getCodeId, codeId)
            .eq(QrcodeScanLog::getScene, QrcodeScanLog.SCENE_CLAIM)
            .orderByDesc(QrcodeScanLog::getId)
            .last("limit 1");
        if (customerId != null) {
            query.eq(QrcodeScanLog::getCustomerId, customerId);
        }
        return scanLogMapper.selectOne(query);
    }

    private void validateBody(QrcodeLocationReportBody body) {
        if (!STATUSES.contains(body.status())) {
            throw new ServiceException("定位状态无效");
        }
        if (!QrcodeLocationRecord.STATUS_AUTHORIZED.equals(body.status())) {
            return;
        }
        if (body.latitude() == null || body.longitude() == null
            || body.latitude().abs().compareTo(BigDecimal.valueOf(90)) > 0
            || body.longitude().abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new ServiceException("定位坐标无效");
        }
        if (body.accuracy() != null && (body.accuracy() < 0 || body.accuracy() > 100000)) {
            throw new ServiceException("定位精度无效");
        }
    }

    private BigDecimal round(BigDecimal value) {
        return value.setScale(3, RoundingMode.HALF_UP);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}

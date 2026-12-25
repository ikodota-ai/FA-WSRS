package org.dromara.fawrs.qrcode.service;

import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.redis.utils.RedisUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeTransferAuth;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.gateway.RedpackCommand;
import org.dromara.fawrs.qrcode.gateway.RedpackResult;
import org.dromara.fawrs.qrcode.gateway.RedpackService;
import org.dromara.fawrs.qrcode.gateway.RedpackStatus;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.redisson.api.RBucket;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class QrcodePaymentService {

    private static final Duration CLAIM_LOCK_TTL = Duration.ofSeconds(30);

    private final QrcodeClaimTicketService ticketService;
    private final QrcodeClaimOrderService orderService;
    private final QrcodeTransferAuthService transferAuthService;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeWeworkCustomerMapper customerMapper;
    private final QrcodeCustomerService customerService;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodePaymentOrderMapper orderMapper;
    private final QrcodeSignService signService;
    private final RedpackService redpackService;
    private final TenantWeworkConfigService weworkConfigService;
    private final WeworkApiClient weworkApiClient;
    private final QrcodeStaffWecomService staffWecomService;

    public LandingModel claimByTicket(String token, String ip, String ua) {
        QrcodeClaimTicket ticket;
        try {
            ticket = ticketService.parse(token);
        } catch (ServiceException e) {
            return LandingModel.of("error", e.getMessage(), "请重新从企业微信欢迎语进入",
                List.of(), LandingModel.Brand.fallback());
        }
        QrcodeUniqueCode code = codeGlobal(ticket.codeId());
        QrcodeWeworkBind bind = code == null ? null : bindGlobal(code.getTenantId(), ticket.bindId());
        if (code == null || bind == null) {
            return LandingModel.of("error", "领取凭证对应的绑定不存在", "请重新添加企业微信",
                List.of(), LandingModel.Brand.fallback());
        }
        return claim(code, bind, ticket);
    }

    public LandingModel claimLegacy(String c, String s, String uid, String ip, String ua) {
        QrcodeUniqueCode code = findGlobal(c);
        if (code == null || !signService.verify(code.getTenantId(), c, code.getActivityId(), s)) {
            return LandingModel.of("error", QrcodeScanService.MSG_INVALID, null,
                List.of(), LandingModel.Brand.fallback());
        }
        TenantWeworkConfig weworkConfig = weworkConfigService.getByTenant(code.getTenantId());
        if (weworkConfigService.supportsWeworkIdentity(weworkConfig)) {
            return reject(code.getId(), uid, "请从企业微信欢迎语中的领取凭证进入");
        }
        if (StringUtils.isBlank(uid)) {
            return reject(code.getId(), null, "请先添加企业微信再领取奖励");
        }
        QrcodeWeworkBind bind = TenantHelper.dynamic(code.getTenantId(), () -> bindMapper.selectOne(
            new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getCodeId, code.getId())
                .eq(QrcodeWeworkBind::getExternalUserid, uid)
                .orderByDesc(QrcodeWeworkBind::getId).last("limit 1")));
        if (bind == null) {
            return reject(code.getId(), uid, "请先添加企业微信再领取奖励");
        }
        QrcodeClaimTicket ticket = new QrcodeClaimTicket(null, bind.getId(), code.getId(),
            LocalDateTime.now().plusDays(1));
        return claim(code, bind, ticket);
    }

    public QrcodePaymentOrder sendOrder(Long orderId) {
        QrcodePaymentOrder order = orderGlobal(orderId);
        if (order == null) {
            throw new ServiceException("发放单不存在");
        }
        if (QrcodePaymentOrder.STATUS_SUCCESS.equals(order.getStatus())) {
            return order;
        }
        if (QrcodePaymentOrder.STATUS_FAILED.equals(order.getStatus())) {
            throw new ServiceException("失败发放单不能使用原商户单号重付");
        }
        if (order.getRequestTime() != null) {
            return syncOrder(orderId);
        }
        orderService.markSending(orderId);
        QrcodePaymentOrder sending = orderGlobal(orderId);
        RedpackCommand command = command(sending, true);
        RedpackResult result;
        try {
            redpackService.assertReady(order.getTenantId());
            result = redpackService.send(command);
        } catch (ServiceException e) {
            result = new RedpackResult(RedpackStatus.FAILED, null, "LOCAL_ERROR", e.getMessage());
        } catch (Exception e) {
            log.warn("[活码领奖] 红包发送结果未知 orderId={} mchBillNo={}", orderId,
                order.getMchBillNo(), e);
            result = new RedpackResult(RedpackStatus.UNKNOWN, null, "SEND_EXCEPTION",
                StrUtil.maxLength(e.getMessage(), 200));
        }
        applyAuthorizationResult(command, result);
        return applyResult(orderId, result);
    }

    public QrcodePaymentOrder syncOrder(Long orderId) {
        QrcodePaymentOrder started = orderService.startQuery(orderId);
        if (started == null || QrcodePaymentOrder.STATUS_SUCCESS.equals(started.getStatus())
            || QrcodePaymentOrder.STATUS_FAILED.equals(started.getStatus())) {
            return started;
        }
        return queryOrder(started);
    }

    public QrcodePaymentOrder syncClaimedOrder(Long orderId) {
        QrcodePaymentOrder order = orderGlobal(orderId);
        if (order == null || QrcodePaymentOrder.STATUS_SUCCESS.equals(order.getStatus())
            || QrcodePaymentOrder.STATUS_FAILED.equals(order.getStatus())) {
            return order;
        }
        return queryOrder(order);
    }

    private QrcodePaymentOrder queryOrder(QrcodePaymentOrder order) {
        Long orderId = order.getId();
        RedpackCommand command = null;
        RedpackResult result;
        try {
            command = command(order, false);
            result = redpackService.query(command);
        } catch (ServiceException e) {
            result = new RedpackResult(RedpackStatus.UNKNOWN, null, "QUERY_CONFIG_ERROR", e.getMessage());
        } catch (Exception e) {
            log.warn("[活码领奖] 红包查询异常 orderId={}", orderId, e);
            result = new RedpackResult(RedpackStatus.UNKNOWN, null, "QUERY_EXCEPTION",
                StrUtil.maxLength(e.getMessage(), 200));
        }
        if (result == null) {
            result = new RedpackResult(RedpackStatus.UNKNOWN, null, "EMPTY_QUERY", "通道未返回查询结果");
        }
        if (command != null) {
            applyAuthorizationResult(command, result);
        }
        return applyResult(orderId, result);
    }

    private LandingModel claim(QrcodeUniqueCode code, QrcodeWeworkBind bind, QrcodeClaimTicket ticket) {
        String userHash = DigestUtil.sha256Hex(bind.getExternalUserid());
        String lockKey = "global:fawrs:qrcode:claim:" + code.getTenantId() + ":"
            + code.getActivityId() + ":" + userHash;
        String lockValue = UUID.randomUUID().toString();
        RBucket<String> lock = RedisUtils.getClient().getBucket(lockKey);
        boolean acquired;
        try {
            acquired = lock.setIfAbsent(lockValue, CLAIM_LOCK_TTL);
        } catch (Exception e) {
            log.error("[活码领奖] Redis 互斥锁不可用，拒绝放行 key={}", lockKey, e);
            return reject(code.getId(), bind.getExternalUserid(), "系统繁忙，请稍后再试");
        }
        if (!acquired) {
            return reject(code.getId(), bind.getExternalUserid(), "正在处理，请勿重复提交");
        }
        try {
            QrcodeActivity activity = TenantHelper.dynamic(code.getTenantId(),
                () -> activityMapper.selectById(code.getActivityId()));
            StaffCheckResult staffCheck = staffWecomService.check(
                code, activity, bind.getExternalUserid());
            if (!staffCheck.passed()) {
                return reject(code.getId(), bind.getExternalUserid(), staffCheck.reason(),
                    staffCheck.result());
            }
            ensureOpenid(bind);
            redpackService.assertReady(code.getTenantId());
            QrcodePaymentOrder order = orderService.createOrder(ticket);
            QrcodePaymentOrder finalOrder = order.getRequestTime() == null
                ? sendOrder(order.getId()) : syncOrder(order.getId());
            if (QrcodePaymentOrder.STATUS_SUCCESS.equals(finalOrder.getStatus())) {
                return LandingModel.of("ok", "领取成功 " + fenToYuan(finalOrder.getAmountFen()) + " 元",
                    "红包已发放到您的企业微信，请注意查收", List.of(), LandingModel.Brand.fallback());
            }
            if (QrcodePaymentOrder.STATUS_FAILED.equals(finalOrder.getStatus())) {
                return LandingModel.of("warn", "红包发放失败",
                    StringUtils.defaultIfBlank(finalOrder.getFailReason(), "请稍后重新点击领取"),
                    List.of(), LandingModel.Brand.fallback());
            }
            if (QrcodePaymentOrder.STATUS_PROCESSING.equals(finalOrder.getStatus())
                && "WAIT_USER_CONFIRM".equals(finalOrder.getChannelStatus())
                && StringUtils.isNotBlank(finalOrder.getPackageInfo())) {
                String statusUrl = "/fawrs/qrcode/claim/ticket?token="
                    + URLEncoder.encode(ticket.token(), StandardCharsets.UTF_8);
                return LandingModel.of("warn", "请确认收款",
                        "确认后微信将转账到您的微信账户", List.of(), LandingModel.Brand.fallback())
                    .withAction(statusUrl, "已完成确认，刷新结果", false, List.of())
                    .withTransfer(finalOrder.getMchId(), finalOrder.getAppid(),
                        finalOrder.getPackageInfo(), finalOrder.getChannelStatus());
            }
            return LandingModel.of("warn", "奖励发放处理中",
                "请稍后在原链接查看，勿重复提交", List.of(), LandingModel.Brand.fallback());
        } catch (ServiceException e) {
            return reject(code.getId(), bind.getExternalUserid(), e.getMessage());
        } finally {
            try {
                lock.compareAndSet(lockValue, null);
            } catch (Exception e) {
                log.warn("[活码领奖] 释放互斥锁失败 key={}", lockKey, e);
            }
        }
    }

    private LandingModel reject(Long codeId, String uid, String reason) {
        return reject(codeId, uid, reason, null);
    }

    private LandingModel reject(Long codeId, String uid, String reason, String staffResult) {
        try {
            orderService.recordReject(codeId, uid, reason, staffResult);
        } catch (Exception e) {
            log.warn("[活码领奖] 拒绝记录写入失败 codeId={} reason={}", codeId, reason, e);
        }
        return LandingModel.of("warn", reason, null, List.of(), LandingModel.Brand.fallback());
    }

    private QrcodePaymentOrder applyResult(Long orderId, RedpackResult result) {
        if (result.status() == RedpackStatus.SUCCESS) {
            return orderService.markSuccess(orderId, result.channelOrderNo(), result.authorizationId());
        }
        if (result.status() == RedpackStatus.FAILED) {
            return orderService.markFailed(orderId, result.failCode(), result.failReason());
        }
        if (result.status() == RedpackStatus.PENDING) {
            return orderService.markProcessing(orderId, result.channelStatus(),
                result.packageInfo(), result.authorizationId());
        }
        return orderService.markUnknown(orderId, result.failCode(), result.failReason());
    }

    private RedpackCommand command(QrcodePaymentOrder order, boolean forSend) {
        return TenantHelper.dynamic(order.getTenantId(), () -> {
            QrcodeWeworkBind bind = bindMapper.selectById(order.getBindId());
            QrcodeActivity activity = activityMapper.selectById(order.getActivityId());
            if (bind == null) {
                throw new ServiceException("企微绑定关系不存在");
            }
            String openid = ensureOpenid(bind);
            String outAuthorizationNo = null;
            boolean authorizationConfirmed = false;
            if (QrcodeClaimLog.CHANNEL_WX_TRANSFER.equals(order.getChannel())
                && TenantWeworkConfig.TRANSFER_MODE_AUTO.equals(order.getTransferMode())) {
                QrcodeTransferAuth authorization = forSend
                    ? transferAuthService.beginOrReuse(order)
                    : transferAuthService.findRelated(order).orElse(null);
                if (authorization != null) {
                    outAuthorizationNo = authorization.getOutAuthorizationNo();
                    authorizationConfirmed = QrcodeTransferAuth.STATUS_AUTHORIZED
                        .equals(authorization.getChannelStatus());
                    if (forSend) {
                        orderService.attachAuthorization(order.getId(), outAuthorizationNo);
                    }
                }
            }
            return new RedpackCommand(order.getTenantId(), bind.getExternalUserid(), openid,
                order.getMchBillNo(), order.getAmountFen(), activity == null ? "扫码领奖" : activity.getName(),
                order.getChannel(), order.getTransferMode(), order.getAppid(), outAuthorizationNo,
                authorizationConfirmed);
        });
    }

    private void applyAuthorizationResult(RedpackCommand command, RedpackResult result) {
        if (command.authorizationNoPresent()
            && TenantWeworkConfig.TRANSFER_MODE_AUTO.equals(command.transferMode())) {
            transferAuthService.applyAuthorizationResult(command.outAuthorizationNo(), result);
        }
    }

    private String ensureOpenid(QrcodeWeworkBind bind) {
        return TenantHelper.dynamic(bind.getTenantId(), () -> {
            TenantWeworkConfig config = weworkConfigService.getByTenant(bind.getTenantId());
            if (!weworkConfigService.supportsWeworkIdentity(config)) {
                return null;
            }
            if (StringUtils.isNotBlank(bind.getOpenidEnc())) {
                return weworkConfigService.decryptOpenid(bind.getOpenidEnc());
            }

            String externalUserid = bind.getExternalUserid();
            if (StringUtils.isBlank(externalUserid)) {
                throw new ServiceException("请先添加企业微信再领取奖励");
            }
            String userHash = DigestUtil.sha256Hex(externalUserid);
            QrcodeWeworkCustomer customer = customerService.ensureCustomer(bind.getTenantId(),
                externalUserid, bind.getContactUserid(), "OAUTH_EXISTING");
            if (bind.getCustomerId() == null) {
                bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
                    .eq(QrcodeWeworkBind::getId, bind.getId())
                    .set(QrcodeWeworkBind::getCustomerId, customer.getId()));
                bind.setCustomerId(customer.getId());
            }
            if (!userHash.equals(bind.getExternalUseridHash())) {
                bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
                    .eq(QrcodeWeworkBind::getId, bind.getId())
                    .set(QrcodeWeworkBind::getExternalUseridHash, userHash));
                bind.setExternalUseridHash(userHash);
            }
            QrcodeWeworkBind cached = bindMapper.selectOne(new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getExternalUseridHash, userHash)
                .isNotNull(QrcodeWeworkBind::getOpenidEnc)
                .orderByDesc(QrcodeWeworkBind::getId).last("limit 1"));
            if (cached != null) {
                bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
                    .eq(QrcodeWeworkBind::getId, bind.getId())
                    .set(QrcodeWeworkBind::getOpenidEnc, cached.getOpenidEnc())
                    .set(QrcodeWeworkBind::getOpenidError, null));
                bind.setOpenidEnc(cached.getOpenidEnc());
                bind.setOpenidError(null);
                updateCustomerOpenid(bind.getCustomerId(), cached.getOpenidEnc(), null);
                return weworkConfigService.decryptOpenid(cached.getOpenidEnc());
            }

            if (externalUserid.startsWith("wo")) {
                recordOpenidError(bind, WeworkApiClient.UNSUPPORTED_EXTERNAL_USERID_MESSAGE);
                throw new ServiceException(WeworkApiClient.UNSUPPORTED_EXTERNAL_USERID_MESSAGE);
            }
            try {
                String openid = weworkApiClient.convertToOpenid(config, externalUserid);
                String openidEnc = weworkConfigService.encryptOpenid(openid);
                bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
                    .eq(QrcodeWeworkBind::getId, bind.getId())
                    .set(QrcodeWeworkBind::getOpenidEnc, openidEnc)
                    .set(QrcodeWeworkBind::getOpenidError, null));
                bind.setOpenidEnc(openidEnc);
                bind.setOpenidError(null);
                updateCustomerOpenid(bind.getCustomerId(), openidEnc, null);
                return openid;
            } catch (ServiceException e) {
                recordOpenidError(bind, e.getMessage());
                throw e;
            }
        });
    }

    private void updateCustomerOpenid(Long customerId, String openidEnc, String openidError) {
        if (customerId == null) {
            return;
        }
        customerMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkCustomer>()
            .eq(QrcodeWeworkCustomer::getId, customerId)
            .set(StringUtils.isNotBlank(openidEnc), QrcodeWeworkCustomer::getOpenidEnc, openidEnc)
            .set(QrcodeWeworkCustomer::getOpenidError, openidError)
            .set(QrcodeWeworkCustomer::getUpdateTime, LocalDateTime.now()));
    }

    private void recordOpenidError(QrcodeWeworkBind bind, String reason) {
        String safeReason = StrUtil.maxLength(StringUtils.defaultIfBlank(reason, "openid 转换失败"), 200);
        bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
            .eq(QrcodeWeworkBind::getId, bind.getId())
            .set(QrcodeWeworkBind::getOpenidError, safeReason));
        updateCustomerOpenid(bind.getCustomerId(), null, safeReason);
    }

    private QrcodeUniqueCode codeGlobal(Long codeId) {
        return TenantHelper.ignore(() -> codeMapper.selectById(codeId));
    }

    private QrcodeWeworkBind bindGlobal(String tenantId, Long bindId) {
        return TenantHelper.dynamic(tenantId, () -> bindMapper.selectById(bindId));
    }

    private QrcodePaymentOrder orderGlobal(Long orderId) {
        return TenantHelper.ignore(() -> orderMapper.selectById(orderId));
    }

    private QrcodeUniqueCode findGlobal(String uniqueValue) {
        return TenantHelper.ignore(() -> codeMapper.selectOne(new LambdaQueryWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getUniqueValue, uniqueValue).last("limit 1")));
    }

    private String fenToYuan(int fen) {
        return String.format("%.2f", fen / 100.0);
    }
}

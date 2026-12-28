package org.dromara.fawrs.qrcode.service;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeActivity;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimTicket;
import org.dromara.fawrs.qrcode.domain.QrcodeCodeCycle;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.QrcodeActivityMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeClaimLogMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper;
import org.dromara.fawrs.risk.service.QrcodeRiskGuard;
import org.dromara.fawrs.sales.domain.SaleOrder;
import org.dromara.fawrs.sales.domain.SaleOrderQrcode;
import org.dromara.fawrs.sales.mapper.SaleOrderMapper;
import org.dromara.fawrs.sales.mapper.SaleOrderQrcodeMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;

@Service
@RequiredArgsConstructor
public class QrcodeClaimOrderService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter BILL_DATE = DateTimeFormatter.BASIC_ISO_DATE;

    private final QrcodePaymentOrderMapper orderMapper;
    private final QrcodeUniqueCodeMapper codeMapper;
    private final QrcodeWeworkBindMapper bindMapper;
    private final QrcodeCustomerService customerService;
    private final QrcodeActivityMapper activityMapper;
    private final QrcodeClaimLogMapper claimLogMapper;
    private final TenantWeworkConfigService configService;
    private final SaleOrderQrcodeMapper orderQrcodeMapper;
    private final SaleOrderMapper saleOrderMapper;
    private final QrcodeRewardDrawService rewardDrawService;
    private final QrcodeClaimConfigService claimConfigService;
    private final QrcodeCycleService cycleService;
    private final QrcodeRiskGuard riskGuard;
    private final QrcodeLocationService locationService;

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder createOrder(QrcodeClaimTicket ticket) {
        if (ticket == null || ticket.codeId() == null || ticket.bindId() == null) {
            throw new ServiceException("领取凭证无效");
        }
        QrcodeUniqueCode code = TenantHelper.ignore(() -> codeMapper.selectById(ticket.codeId()));
        if (code == null) {
            throw new ServiceException("溯源码不存在");
        }
        return TenantHelper.dynamic(code.getTenantId(), () -> doCreateOrder(ticket, code));
    }

    @Transactional(rollbackFor = Exception.class)
    public void markSending(Long orderId) {
        QrcodePaymentOrder order = orderGlobal(orderId);
        if (order == null || !QrcodePaymentOrder.STATUS_PROCESSING.equals(order.getStatus())) {
            return;
        }
        TenantHelper.dynamic(order.getTenantId(), () -> {
            LocalDateTime now = LocalDateTime.now();
            orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .eq(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING)
                .isNull(QrcodePaymentOrder::getRequestTime)
                .set(QrcodePaymentOrder::getRequestTime, now)
                .set(QrcodePaymentOrder::getLastQueryTime, now)
                .set(QrcodePaymentOrder::getUpdateTime, now));
            return null;
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder startQuery(Long orderId) {
        QrcodePaymentOrder snapshot = orderGlobal(orderId);
        if (snapshot == null || isTerminal(snapshot.getStatus())) {
            return snapshot;
        }
        return TenantHelper.dynamic(snapshot.getTenantId(), () -> {
            QrcodePaymentOrder current = orderMapper.selectById(orderId);
            if (current == null || isTerminal(current.getStatus())) {
                return current;
            }
            LocalDateTime now = LocalDateTime.now();
            int nextCount = queryCount(current) + 1;
            orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .setSql("query_count = query_count + 1")
                .set(QrcodePaymentOrder::getLastQueryTime, now)
                .set(QrcodePaymentOrder::getNextQueryTime, now.plus(queryDelay(nextCount)))
                .set(QrcodePaymentOrder::getUpdateTime, now));
            return orderMapper.selectById(orderId);
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean claimDueQuery(QrcodePaymentOrder candidate) {
        if (candidate == null || candidate.getId() == null || isTerminal(candidate.getStatus())) {
            return false;
        }
        return TenantHelper.dynamic(candidate.getTenantId(), () -> {
            LocalDateTime now = LocalDateTime.now();
            int nextCount = queryCount(candidate) + 1;
            LambdaUpdateWrapper<QrcodePaymentOrder> update = new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, candidate.getId())
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN);
            if (candidate.getNextQueryTime() == null) {
                update.isNull(QrcodePaymentOrder::getNextQueryTime);
            } else {
                update.eq(QrcodePaymentOrder::getNextQueryTime, candidate.getNextQueryTime());
            }
            int updated = orderMapper.update(null, update
                .setSql("query_count = query_count + 1")
                .set(QrcodePaymentOrder::getLastQueryTime, now)
                .set(QrcodePaymentOrder::getNextQueryTime, now.plus(queryDelay(nextCount)))
                .set(QrcodePaymentOrder::getUpdateTime, now));
            return updated == 1;
        });
    }

    public Duration queryDelay(int queryCount) {
        if (queryCount <= 1) {
            return Duration.ofMinutes(1);
        }
        if (queryCount == 2) {
            return Duration.ofMinutes(2);
        }
        if (queryCount == 3) {
            return Duration.ofMinutes(5);
        }
        if (queryCount == 4) {
            return Duration.ofMinutes(10);
        }
        if (queryCount == 5) {
            return Duration.ofMinutes(30);
        }
        return Duration.ofMinutes(60);
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder markSuccess(Long orderId, String channelOrderNo) {
        return markSuccess(orderId, channelOrderNo, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder markSuccess(Long orderId, String channelOrderNo,
                                           String authorizationId) {
        QrcodePaymentOrder snapshot = orderGlobal(orderId);
        if (snapshot == null) {
            throw new ServiceException("发放单不存在");
        }
        if (QrcodePaymentOrder.STATUS_SUCCESS.equals(snapshot.getStatus())) {
            return snapshot;
        }
        return TenantHelper.dynamic(snapshot.getTenantId(), () -> {
            QrcodePaymentOrder order = orderMapper.selectById(orderId);
            if (QrcodePaymentOrder.STATUS_SUCCESS.equals(order.getStatus())) {
                return order;
            }
            if (QrcodePaymentOrder.STATUS_FAILED.equals(order.getStatus())) {
                throw new ServiceException("失败发放单不能转为成功");
            }
            LocalDateTime now = LocalDateTime.now();
            int updated = orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .set(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_SUCCESS)
                .set(QrcodePaymentOrder::getChannelOrderNo, channelOrderNo)
                .set(StringUtils.isNotBlank(authorizationId),
                    QrcodePaymentOrder::getAuthorizationId, StrUtil.maxLength(authorizationId, 128))
                .set(QrcodePaymentOrder::getFailCode, null)
                .set(QrcodePaymentOrder::getFailReason, null)
                .set(QrcodePaymentOrder::getSuccessTime, now)
                .set(QrcodePaymentOrder::getNextQueryTime, null)
                .set(QrcodePaymentOrder::getUpdateTime, now));
            if (updated == 0) {
                QrcodePaymentOrder current = orderMapper.selectOne(
                    new LambdaQueryWrapper<QrcodePaymentOrder>()
                        .eq(QrcodePaymentOrder::getId, orderId)
                        .last("for update"));
                if (QrcodePaymentOrder.STATUS_SUCCESS.equals(current.getStatus())) {
                    return current;
                }
                throw new ServiceException("发放单状态不允许转为成功");
            }
            QrcodeWeworkBind bind = bindMapper.selectById(order.getBindId());
            String externalUid = bind == null ? null : bind.getExternalUserid();
            int flipped = codeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getId, order.getCodeId())
                .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
                .eq(QrcodeUniqueCode::getClaimInflightNo, order.getMchBillNo())
                .set(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_CLAIMED)
                .set(QrcodeUniqueCode::getClaimUser, mask(externalUid))
                .set(QrcodeUniqueCode::getClaimAmount, order.getAmountFen())
                .set(QrcodeUniqueCode::getClaimTime, now)
                .set(QrcodeUniqueCode::getClaimInflightNo, null)
                .set(QrcodeUniqueCode::getUpdateTime, now));
            if (flipped == 0) {
                QrcodeUniqueCode code = codeMapper.selectById(order.getCodeId());
                if (code == null || !QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
                    throw new ServiceException("溯源码领取状态更新失败");
                }
            }
            if (order.getCycleId() != null) {
                cycleService.markClaimed(order.getCycleId(), now);
            }
            insertSuccessLog(order, externalUid, channelOrderNo, now);
            return orderMapper.selectById(orderId);
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public void attachAuthorization(Long orderId, String outAuthorizationNo) {
        if (orderId == null || StringUtils.isBlank(outAuthorizationNo)) {
            return;
        }
        QrcodePaymentOrder snapshot = orderGlobal(orderId);
        if (snapshot == null || isTerminal(snapshot.getStatus())) {
            return;
        }
        TenantHelper.dynamic(snapshot.getTenantId(), () -> {
            orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .set(QrcodePaymentOrder::getAuthorizationId, outAuthorizationNo)
                .set(QrcodePaymentOrder::getUpdateTime, LocalDateTime.now()));
            return null;
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder markFailed(Long orderId, String failCode, String reason) {
        QrcodePaymentOrder snapshot = orderGlobal(orderId);
        if (snapshot == null) {
            throw new ServiceException("发放单不存在");
        }
        if (QrcodePaymentOrder.STATUS_FAILED.equals(snapshot.getStatus())) {
            return snapshot;
        }
        if (QrcodePaymentOrder.STATUS_SUCCESS.equals(snapshot.getStatus())) {
            throw new ServiceException("成功发放单不能转为失败");
        }
        return TenantHelper.dynamic(snapshot.getTenantId(), () -> {
            QrcodePaymentOrder order = orderMapper.selectById(orderId);
            LocalDateTime now = LocalDateTime.now();
            int updated = orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .set(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_FAILED)
                .set(QrcodePaymentOrder::getFailCode, StrUtil.maxLength(StringUtils.blankToDefault(failCode,
                    "REDPACK_FAILED"), 64))
                .set(QrcodePaymentOrder::getFailReason, StrUtil.maxLength(
                    StringUtils.blankToDefault(reason, "红包发放失败"), 500))
                .set(QrcodePaymentOrder::getNextQueryTime, null)
                .set(QrcodePaymentOrder::getUpdateTime, now));
            if (updated == 0) {
                return orderMapper.selectById(orderId);
            }
            activityMapper.update(null, new LambdaUpdateWrapper<QrcodeActivity>()
                .eq(QrcodeActivity::getId, order.getActivityId())
                .setSql("budget_used_fen = greatest(budget_used_fen - " + order.getAmountFen() + ", 0)"));
            rewardDrawService.release(order.getTenantId(), order.getPrizeId());
            codeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
                .eq(QrcodeUniqueCode::getId, order.getCodeId())
                .eq(QrcodeUniqueCode::getClaimInflightNo, order.getMchBillNo())
                .set(QrcodeUniqueCode::getClaimInflightNo, null)
                .set(QrcodeUniqueCode::getClaimBindId, null)
                .set(QrcodeUniqueCode::getUpdateTime, now));
            insertFailLog(order, reason, now);
            return orderMapper.selectById(orderId);
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder markUnknown(Long orderId, String failCode, String reason) {
        QrcodePaymentOrder snapshot = orderGlobal(orderId);
        if (snapshot == null || QrcodePaymentOrder.STATUS_SUCCESS.equals(snapshot.getStatus())
            || QrcodePaymentOrder.STATUS_FAILED.equals(snapshot.getStatus())) {
            return snapshot;
        }
        return TenantHelper.dynamic(snapshot.getTenantId(), () -> {
            QrcodePaymentOrder order = orderMapper.selectById(orderId);
            LocalDateTime now = LocalDateTime.now();
            int queryCount = queryCount(order);
            orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .set(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_UNKNOWN)
                .set(QrcodePaymentOrder::getFailCode, StrUtil.maxLength(
                    StringUtils.blankToDefault(failCode, "UNKNOWN"), 64))
                .set(QrcodePaymentOrder::getFailReason, StrUtil.maxLength(
                    StringUtils.blankToDefault(reason, "发放结果未知"), 500))
                .set(QrcodePaymentOrder::getLastQueryTime, now)
                .set(QrcodePaymentOrder::getNextQueryTime, now.plus(queryDelay(queryCount)))
                .set(QrcodePaymentOrder::getUpdateTime, now));
            return orderMapper.selectById(orderId);
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public QrcodePaymentOrder markProcessing(Long orderId, String channelStatus,
                                             String packageInfo, String authorizationId) {
        QrcodePaymentOrder snapshot = orderGlobal(orderId);
        if (snapshot == null || isTerminal(snapshot.getStatus())) {
            return snapshot;
        }
        return TenantHelper.dynamic(snapshot.getTenantId(), () -> {
            QrcodePaymentOrder current = orderMapper.selectById(orderId);
            if (current == null || isTerminal(current.getStatus())) {
                return current;
            }
            LocalDateTime now = LocalDateTime.now();
            orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getId, orderId)
                .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                    QrcodePaymentOrder.STATUS_UNKNOWN)
                .set(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING)
                .set(QrcodePaymentOrder::getChannelStatus, StrUtil.maxLength(
                    StringUtils.blankToDefault(channelStatus, "PROCESSING"), 40))
                .set(StringUtils.isNotBlank(packageInfo), QrcodePaymentOrder::getPackageInfo,
                    StrUtil.maxLength(packageInfo, 1024))
                .set(StringUtils.isNotBlank(authorizationId), QrcodePaymentOrder::getAuthorizationId,
                    StrUtil.maxLength(authorizationId, 128))
                .set(QrcodePaymentOrder::getNextQueryTime,
                    now.plus(queryDelay(queryCount(current))))
                .set(QrcodePaymentOrder::getUpdateTime, now));
            return orderMapper.selectById(orderId);
        });
    }

    private boolean isTerminal(String status) {
        return QrcodePaymentOrder.STATUS_SUCCESS.equals(status)
            || QrcodePaymentOrder.STATUS_FAILED.equals(status);
    }

    private int queryCount(QrcodePaymentOrder order) {
        return order == null || order.getQueryCount() == null ? 0 : order.getQueryCount();
    }

    public QrcodePaymentOrder findInflightByCode(Long codeId, Long cycleId) {
        return TenantHelper.ignore(() -> orderMapper.selectOne(new LambdaQueryWrapper<QrcodePaymentOrder>()
            .eq(QrcodePaymentOrder::getCodeId, codeId)
            .eq(cycleId != null, QrcodePaymentOrder::getCycleId, cycleId)
            .in(QrcodePaymentOrder::getStatus, QrcodePaymentOrder.STATUS_PROCESSING,
                QrcodePaymentOrder.STATUS_UNKNOWN)
            .orderByDesc(QrcodePaymentOrder::getId)
            .last("limit 1")));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordReject(Long codeId, String externalUserid, String reason) {
        recordReject(codeId, externalUserid, reason, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordReject(Long codeId, String externalUserid, String reason, String staffResult) {
        if (codeId == null || StringUtils.isBlank(reason)) {
            return;
        }
        QrcodeUniqueCode code = TenantHelper.ignore(() -> codeMapper.selectById(codeId));
        if (code == null) {
            return;
        }
        TenantHelper.dynamic(code.getTenantId(), () -> {
            QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
            if (activity == null) {
                return null;
            }
            QrcodeClaimLog log = baseLog(code, activity, externalUserid, null,
                QrcodeClaimLog.STATUS_FAIL, StrUtil.maxLength(reason, 255));
            log.setWecomStaffResult(staffResult);
            claimLogMapper.insert(log);
            return null;
        });
    }

    private QrcodePaymentOrder doCreateOrder(QrcodeClaimTicket ticket, QrcodeUniqueCode code) {
        QrcodeWeworkBind bind = bindMapper.selectById(ticket.bindId());
        if (bind == null || !code.getId().equals(bind.getCodeId())
            || !code.getTenantId().equals(bind.getTenantId())
            || StringUtils.isBlank(bind.getExternalUserid())) {
            throw new ServiceException("请先添加企业微信再领取奖励");
        }
        if (bind.getCustomerId() == null) {
            QrcodeWeworkCustomer customer = customerService.ensureCustomer(code.getTenantId(),
                bind.getExternalUserid(), bind.getContactUserid(), "OAUTH_EXISTING");
            bind.setCustomerId(customer.getId());
            bindMapper.update(null, new LambdaUpdateWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getId, bind.getId())
                .set(QrcodeWeworkBind::getCustomerId, customer.getId()));
        }
        if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus())) {
            throw new ServiceException("该奖励已领取，谨防假冒");
        }
        if (!QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            throw new ServiceException("该商品尚未完成销售登记，暂不能领取奖励");
        }
        QrcodeCodeCycle cycle = cycleService.requireCurrent(code);
        if (!QrcodeCodeCycle.STATUS_REPORTED.equals(cycle.getStatus())) {
            throw new ServiceException("该商品当前销售周期不可领取奖励");
        }
        riskGuard.assertClaimAllowed(code, cycle);
        String userHash = DigestUtil.sha256Hex(bind.getExternalUserid());
        if (StringUtils.isNotBlank(code.getClaimInflightNo())) {
            QrcodePaymentOrder existing = findInflightByCode(code.getId(), cycle.getId());
            if (existing != null) {
                if (!userHash.equals(existing.getUserHash())) {
                    throw new ServiceException("该奖品正在领取或已被领取");
                }
                return existing;
            }
            throw new ServiceException("该奖品正在处理，请勿重复提交");
        }
        QrcodeActivity activity = activityMapper.selectById(code.getActivityId());
        String windowReject = windowReject(activity);
        if (windowReject != null) {
            throw new ServiceException(windowReject);
        }
        validateMerchantScope(code, activity);
        locationService.assertClaimAllowed(activity, code, cycle, ticket.bindId(), LocalDateTime.now());
        TenantWeworkConfig config = configService.getByTenant(code.getTenantId());
        QrcodeRewardDecision reward = null;
        int amountFen;
        if (QrcodePrizeService.isPool(activity.getRewardRule())) {
            reward = rewardDrawService.drawAndOccupy(activity);
            amountFen = reward.amountFen();
        } else {
            amountFen = drawAmount(activity);
        }
        try {
            int minimum = claimConfigService.minimumAmountFen();
            if (amountFen < minimum) {
                throw new ServiceException("活动红包金额低于系统最低限制");
            }
            configService.validateAmountLimit(config, amountFen);
        } catch (ServiceException e) {
            if (reward != null) {
                rewardDrawService.release(code.getTenantId(), reward.prizeId());
            }
            throw e;
        }

        if (!reserveBudget(activity, amountFen)) {
            if (reward == null || reward.fallback()) {
                if (reward != null) {
                    rewardDrawService.release(code.getTenantId(), reward.prizeId());
                }
                throw new ServiceException("活动红包已发完，敬请关注下期");
            }
            rewardDrawService.release(code.getTenantId(), reward.prizeId());
            reward = rewardDrawService.occupyFallback(activity);
            if (reward == null) {
                throw new ServiceException("活动红包已发完，敬请关注下期");
            }
            amountFen = reward.amountFen();
            boolean amountValid = amountFen >= claimConfigService.minimumAmountFen();
            if (amountValid) {
                try {
                    configService.validateAmountLimit(config, amountFen);
                } catch (ServiceException ignored) {
                    amountValid = false;
                }
            }
            if (!amountValid || !reserveBudget(activity, amountFen)) {
                rewardDrawService.release(code.getTenantId(), reward.prizeId());
                throw new ServiceException("活动红包已发完，敬请关注下期");
            }
        }

        LocalDateTime now = LocalDateTime.now();
        QrcodePaymentOrder order = new QrcodePaymentOrder();
        order.setTenantId(code.getTenantId());
        order.setCodeId(code.getId());
        order.setCycleId(cycle.getId());
        order.setUniqueValue(code.getUniqueValue());
        order.setActivityId(activity.getId());
        order.setBindId(bind.getId());
        order.setUserHash(userHash);
        order.setCustomerId(bind.getCustomerId());
        order.setAmountFen(amountFen);
        if (reward != null) {
            order.setPrizeId(reward.prizeId());
            order.setPrizeName(reward.prizeName());
        }
        if (config != null && TenantWeworkConfig.PROVIDER_WEWORK.equals(config.getProvider())) {
            order.setChannel(QrcodeClaimLog.CHANNEL_WEWORK_REDPACK);
        } else if (config != null && TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            order.setChannel(QrcodeClaimLog.CHANNEL_WX_TRANSFER);
            order.setAppid(config.getTransferAppid());
            order.setTransferMode(config.getTransferMode());
        } else {
            order.setChannel(QrcodeClaimLog.CHANNEL_MOCK);
        }
        order.setMchId(config == null ? null : config.getMchId());
        order.setStatus(QrcodePaymentOrder.STATUS_PROCESSING);
        order.setQueryCount(0);
        order.setCreateTime(now);
        order.setUpdateTime(now);
        orderMapper.insert(order);

        String mchPrefix = config != null && StringUtils.isNotBlank(config.getMchId())
            ? config.getMchId() : "MOCK";
        String mchBillNo = mchPrefix + LocalDate.now().format(BILL_DATE)
            + String.format("%010d", order.getId());
        if (mchBillNo.length() > 32) {
            throw new ServiceException("商户号过长，无法生成合规商户单号");
        }
        order.setMchBillNo(mchBillNo);
        orderMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentOrder>()
            .eq(QrcodePaymentOrder::getId, order.getId())
            .set(QrcodePaymentOrder::getMchBillNo, mchBillNo)
            .set(QrcodePaymentOrder::getUpdateTime, now));

        int locked = codeMapper.update(null, new LambdaUpdateWrapper<QrcodeUniqueCode>()
            .eq(QrcodeUniqueCode::getId, code.getId())
            .eq(QrcodeUniqueCode::getStatus, QrcodeUniqueCode.STATUS_REPORTED)
            .isNull(QrcodeUniqueCode::getClaimInflightNo)
            .set(QrcodeUniqueCode::getClaimInflightNo, mchBillNo)
            .set(QrcodeUniqueCode::getClaimBindId, bind.getId())
            .set(QrcodeUniqueCode::getUpdateTime, now));
        if (locked != 1) {
            throw new ServiceException("该奖品正在领取或已被领取");
        }
        return order;
    }

    private boolean reserveBudget(QrcodeActivity activity, int amountFen) {
        int updated = activityMapper.update(null, new LambdaUpdateWrapper<QrcodeActivity>()
            .eq(QrcodeActivity::getId, activity.getId())
            .and(wrapper -> wrapper.eq(QrcodeActivity::getBudgetLimitFen, 0L)
                .or(other -> other.apply("budget_used_fen + {0} <= budget_limit_fen", amountFen)))
            .setSql("budget_used_fen = budget_used_fen + " + amountFen));
        return updated == 1;
    }

    private void validateMerchantScope(QrcodeUniqueCode code, QrcodeActivity activity) {
        if (activity == null || StringUtils.isBlank(activity.getMerchantScope())) {
            return;
        }
        SaleOrderQrcode link = orderQrcodeMapper.selectOne(new LambdaQueryWrapper<SaleOrderQrcode>()
            .eq(SaleOrderQrcode::getCodeId, code.getId())
            .orderByDesc(SaleOrderQrcode::getId).last("limit 1"));
        SaleOrder order = link == null ? null : saleOrderMapper.selectById(link.getOrderId());
        String merchantId = order == null || order.getMerchantId() == null
            ? null : String.valueOf(order.getMerchantId());
        boolean allowed = merchantId != null && Arrays.stream(activity.getMerchantScope().split(","))
            .map(String::trim)
            .map(token -> token.replace("[", "").replace("]", "").replace("\"", "").trim())
            .filter(StringUtils::isNotBlank)
            .anyMatch(token -> token.equals(merchantId));
        if (!allowed) {
            throw new ServiceException("当前商家不在该活动的参与范围内");
        }
    }

    private String windowReject(QrcodeActivity activity) {
        if (activity == null || !QrcodeActivity.STATUS_ENABLED.equals(activity.getStatus())) {
            return "活动未开始或已结束，敬请关注";
        }
        if (!QrcodeActivity.claimEnabled(activity)) {
            return "该活动未开启领奖";
        }
        LocalDateTime now = LocalDateTime.now();
        if (activity.getClaimStartTime() != null && now.isBefore(activity.getClaimStartTime())) {
            return "活动未开始，敬请关注";
        }
        if (activity.getClaimEndTime() != null && now.isAfter(activity.getClaimEndTime())) {
            return "活动已结束，敬请关注";
        }
        return null;
    }

    private int drawAmount(QrcodeActivity activity) {
        JSONObject rule = JSONUtil.parseObj(activity.getRewardRule());
        if ("random".equals(rule.getStr("type"))) {
            int min = ((Number) rule.getOrDefault("minFen", 1)).intValue();
            int max = ((Number) rule.getOrDefault("maxFen", min)).intValue();
            return min + RANDOM.nextInt(Math.max(1, max - min + 1));
        }
        return ((Number) rule.getOrDefault("amountFen", 0)).intValue();
    }

    private void insertSuccessLog(QrcodePaymentOrder order, String externalUid,
                                  String channelOrderNo, LocalDateTime now) {
        QrcodeClaimLog log = new QrcodeClaimLog();
        log.setTenantId(order.getTenantId());
        log.setCodeId(order.getCodeId());
        log.setCycleId(order.getCycleId());
        log.setBindId(order.getBindId());
        QrcodeWeworkBind bind = bindMapper.selectById(order.getBindId());
        if (bind != null) {
            log.setCustomerId(bind.getCustomerId());
            log.setExternalUseridHash(bind.getExternalUseridHash());
        }
        log.setUniqueValue(order.getUniqueValue());
        log.setActivityId(order.getActivityId());
        log.setExternalUserid(mask(externalUid));
        log.setAmountFen(order.getAmountFen());
        log.setPrizeId(order.getPrizeId());
        log.setPrizeName(order.getPrizeName());
        log.setChannel(order.getChannel());
        log.setChannelOrderNo(channelOrderNo);
        log.setStatus(QrcodeClaimLog.STATUS_SUCCESS);
        log.setSuccessUk(successUk(order));
        log.setCreateTime(now);
        try {
            claimLogMapper.insert(log);
        } catch (DuplicateKeyException ignored) {
            // 重复回调以成功领取记录为准
        }
    }

    private void insertFailLog(QrcodePaymentOrder order, String reason, LocalDateTime now) {
        QrcodeClaimLog log = new QrcodeClaimLog();
        log.setTenantId(order.getTenantId());
        log.setCodeId(order.getCodeId());
        log.setCycleId(order.getCycleId());
        log.setUniqueValue(order.getUniqueValue());
        log.setActivityId(order.getActivityId());
        QrcodeWeworkBind bind = bindMapper.selectById(order.getBindId());
        log.setBindId(order.getBindId());
        log.setExternalUserid(mask(bind == null ? null : bind.getExternalUserid()));
        if (bind != null) {
            log.setCustomerId(bind.getCustomerId());
            log.setExternalUseridHash(bind.getExternalUseridHash());
        }
        log.setAmountFen(order.getAmountFen());
        log.setPrizeId(order.getPrizeId());
        log.setPrizeName(order.getPrizeName());
        log.setChannel(order.getChannel());
        log.setStatus(QrcodeClaimLog.STATUS_FAIL);
        log.setFailReason(StrUtil.maxLength(StringUtils.blankToDefault(reason, "红包发放失败"), 255));
        log.setSuccessUk("F-" + order.getId() + "-" + RandomUtil.randomString(12));
        log.setCreateTime(now);
        claimLogMapper.insert(log);
    }

    private QrcodeClaimLog baseLog(QrcodeUniqueCode code, QrcodeActivity activity, String externalUid,
                                   Integer amountFen, String status, String reason) {
        QrcodeClaimLog log = new QrcodeClaimLog();
        log.setTenantId(code.getTenantId());
        log.setCodeId(code.getId());
        log.setCycleId(code.getCurrentCycleId());
        log.setUniqueValue(code.getUniqueValue());
        log.setActivityId(activity.getId());
        log.setClaimSalespersonId(code.getClaimSalespersonId());
        log.setExternalUserid(mask(externalUid));
        log.setAmountFen(amountFen);
        log.setStatus(status);
        log.setFailReason(reason);
        log.setSuccessUk(QrcodeClaimLog.STATUS_SUCCESS.equals(status)
            ? code.getCurrentCycleId() == null
                ? code.getUniqueValue() : "cycle:" + code.getCurrentCycleId()
            : "F" + RandomUtil.randomString(16));
        log.setCreateTime(LocalDateTime.now());
        return log;
    }

    private String successUk(QrcodePaymentOrder order) {
        return order.getCycleId() == null
            ? order.getUniqueValue() : "cycle:" + order.getCycleId();
    }

    private QrcodePaymentOrder orderGlobal(Long orderId) {
        return TenantHelper.ignore(() -> orderMapper.selectById(orderId));
    }

    private static String mask(String uid) {
        if (StringUtils.isBlank(uid)) {
            return "";
        }
        if (uid.length() <= 2) {
            return "**";
        }
        return uid.substring(0, 2) + "***" + uid.substring(uid.length() - 2);
    }
}

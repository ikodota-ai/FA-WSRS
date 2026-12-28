package org.dromara.fawrs.commission.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffPayoutEvent;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.mapper.StaffPayoutEventMapper;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.service.WxTransferCallbackException;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Crypto;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Signer;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class StaffPayoutCallbackService {

    private static final long MAX_TIMESTAMP_SKEW_SECONDS = 300;

    private final TenantWeworkConfigService configService;
    private final WxPayV3Signer signer;
    private final StaffPayoutEventMapper eventMapper;
    private final StaffWxPayoutService wxPayoutService;

    public String handle(String tenantId, String timestamp, String nonce,
                         String signature, String serial, String body) {
        if (StringUtils.isAnyBlank(tenantId, timestamp, nonce, signature, body)) {
            throw new WxTransferCallbackException(401, "回调请求缺少验签参数");
        }
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (config == null || !TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            throw new WxTransferCallbackException(401, "租户未启用新版商家转账");
        }
        verifyTimestamp(timestamp);
        String publicKey = configService.wechatpayPublicKeyOf(config);
        if (StringUtils.isBlank(publicKey)) {
            throw new WxTransferCallbackException(401, "租户未配置微信支付公钥");
        }
        if (StringUtils.isNotBlank(serial) && StringUtils.isNotBlank(config.getWechatpayPublicKeyId())
            && !Objects.equals(serial, config.getWechatpayPublicKeyId())) {
            throw new WxTransferCallbackException(401, "微信支付公钥序列号不匹配");
        }
        if (!signer.verify(timestamp, nonce, body, signature, publicKey)) {
            throw new WxTransferCallbackException(401, "微信支付回调验签失败");
        }
        return TenantHelper.ignore(() -> process(tenantId, body, config));
    }

    private String process(String tenantId, String body, TenantWeworkConfig config) {
        JSONObject envelope = parseObject(body, "回调报文不是合法 JSON");
        String eventId = envelope.getStr("id");
        JSONObject resource = envelope.getJSONObject("resource");
        if (StringUtils.isBlank(eventId) || resource == null) {
            throw new WxTransferCallbackException(400, "回调缺少事件 id 或 resource");
        }
        String plaintext;
        try {
            plaintext = WxPayV3Crypto.decryptResource(configService.apiV3KeyOf(config),
                resource.getStr("associated_data"), resource.getStr("nonce"),
                resource.getStr("ciphertext"));
        } catch (RuntimeException e) {
            throw new WxTransferCallbackException(400, "回调资源解密失败", e);
        }
        JSONObject data = parseObject(plaintext, "回调资源不是合法 JSON");
        String payoutNo = data.getStr("out_bill_no");
        if (StringUtils.isBlank(payoutNo)) {
            throw new WxTransferCallbackException(400, "回调缺少商户转账单号");
        }

        StaffPayoutOrder order;
        try {
            order = wxPayoutService.requireByPayoutNo(tenantId, payoutNo);
        } catch (ServiceException e) {
            throw new WxTransferCallbackException(400, "店员佣金付款单不存在");
        }
        validatePayment(config, order, data);

        StaffPayoutEvent event = recordEvent(envelope, data, tenantId, payoutNo);
        if (StaffPayoutEvent.PROCESS_PROCESSED.equals(event.getProcessStatus())) {
            return "SUCCESS";
        }
        StaffPayoutOrder current = wxPayoutService.syncByPayoutNo(tenantId, payoutNo, LocalDateTime.now());
        if (current == null || current.inflight()) {
            throw new WxTransferCallbackException(500, "支付结果暂无法确认，等待微信重试");
        }
        markProcessed(event.getId());
        return "SUCCESS";
    }

    private void validatePayment(TenantWeworkConfig config, StaffPayoutOrder order,
                                 JSONObject data) {
        if (!StaffCommissionConfig.CHANNEL_WX_TRANSFER.equals(order.getChannel())) {
            throw new WxTransferCallbackException(400, "付款单不是店员微信转账通道");
        }
        String mchId = StringUtils.blankToDefault(data.getStr("mchid"), data.getStr("mch_id"));
        if (!Objects.equals(mchId, config.getMchId()) || !Objects.equals(mchId, order.getMchId())) {
            throw new WxTransferCallbackException(400, "回调商户号与付款单不一致");
        }
        if (!Objects.equals(data.getStr("appid"), order.getAppid())) {
            throw new WxTransferCallbackException(400, "回调 AppID 与付款单不一致");
        }
        Integer amount = data.getInt("transfer_amount");
        if (amount == null || !Objects.equals(amount, order.getAmountFen())) {
            throw new WxTransferCallbackException(400, "回调金额与付款单不一致");
        }
    }

    private StaffPayoutEvent recordEvent(JSONObject envelope, JSONObject data,
                                         String tenantId, String payoutNo) {
        String eventId = envelope.getStr("id");
        StaffPayoutEvent existing = findEvent(tenantId, eventId);
        if (existing != null) {
            if (StringUtils.isNotBlank(existing.getPayoutNo())
                && !Objects.equals(existing.getPayoutNo(), payoutNo)) {
                throw new WxTransferCallbackException(400, "事件已绑定其他商户转账单号");
            }
            return existing;
        }
        LocalDateTime now = LocalDateTime.now();
        StaffPayoutEvent event = new StaffPayoutEvent();
        event.setTenantId(tenantId);
        event.setEventId(eventId);
        event.setPayoutNo(payoutNo);
        event.setEventType(StrUtil.maxLength(envelope.getStr("event_type"), 64));
        event.setChannelStatus(StrUtil.maxLength(data.getStr("state"), 40));
        event.setProcessStatus(StaffPayoutEvent.PROCESS_RECEIVED);
        event.setCreateTime(now);
        event.setUpdateTime(now);
        try {
            eventMapper.insert(event);
            return event;
        } catch (DuplicateKeyException e) {
            StaffPayoutEvent concurrent = findEvent(tenantId, eventId);
            if (concurrent == null) {
                throw e;
            }
            return concurrent;
        }
    }

    private StaffPayoutEvent findEvent(String tenantId, String eventId) {
        return eventMapper.selectOne(new LambdaQueryWrapper<StaffPayoutEvent>()
            .eq(StaffPayoutEvent::getTenantId, tenantId)
            .eq(StaffPayoutEvent::getEventId, eventId)
            .last("limit 1"));
    }

    private void markProcessed(Long eventId) {
        eventMapper.update(null, new LambdaUpdateWrapper<StaffPayoutEvent>()
            .eq(StaffPayoutEvent::getId, eventId)
            .set(StaffPayoutEvent::getProcessStatus, StaffPayoutEvent.PROCESS_PROCESSED)
            .set(StaffPayoutEvent::getUpdateTime, LocalDateTime.now()));
    }

    private void verifyTimestamp(String timestamp) {
        try {
            long callbackTime = Long.parseLong(timestamp);
            if (Math.abs(Instant.now().getEpochSecond() - callbackTime) > MAX_TIMESTAMP_SKEW_SECONDS) {
                throw new WxTransferCallbackException(401, "回调时间戳已过期");
            }
        } catch (NumberFormatException e) {
            throw new WxTransferCallbackException(401, "回调时间戳不合法");
        }
    }

    private JSONObject parseObject(String body, String message) {
        try {
            JSONObject parsed = JSONUtil.parseObj(body);
            if (parsed.isEmpty()) {
                throw new WxTransferCallbackException(400, message);
            }
            return parsed;
        } catch (WxTransferCallbackException e) {
            throw e;
        } catch (Exception e) {
            throw new WxTransferCallbackException(400, message);
        }
    }
}

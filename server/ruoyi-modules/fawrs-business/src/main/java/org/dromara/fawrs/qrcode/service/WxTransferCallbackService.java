package org.dromara.fawrs.qrcode.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeClaimLog;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentEvent;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentEventMapper;
import org.dromara.fawrs.qrcode.mapper.QrcodePaymentOrderMapper;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Crypto;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Signer;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class WxTransferCallbackService {

    private static final long MAX_TIMESTAMP_SKEW_SECONDS = 300;

    private final TenantWeworkConfigService configService;
    private final WxPayV3Signer signer;
    private final QrcodePaymentOrderMapper orderMapper;
    private final QrcodePaymentEventMapper eventMapper;
    private final QrcodePaymentService paymentService;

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
        String outBillNo = data.getStr("out_bill_no");
        if (StringUtils.isBlank(outBillNo)) {
            throw new WxTransferCallbackException(400, "回调缺少商户转账单号");
        }

        QrcodePaymentOrder order = findOrder(tenantId, outBillNo);
        validatePayment(config, order, data);
        QrcodePaymentEvent event = recordEvent(envelope, data, tenantId, outBillNo);
        if (QrcodePaymentEvent.PROCESS_PROCESSED.equals(event.getProcessStatus())) {
            return "SUCCESS";
        }

        QrcodePaymentOrder current;
        try {
            current = paymentService.syncClaimedOrder(order.getId());
        } catch (Exception e) {
            throw new WxTransferCallbackException(500, "支付结果查询异常，等待微信重试", e);
        }
        if (current == null || QrcodePaymentOrder.STATUS_UNKNOWN.equals(current.getStatus())) {
            throw new WxTransferCallbackException(500, "支付结果暂无法确认，等待微信重试");
        }
        markProcessed(event.getId());
        return "SUCCESS";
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

    private QrcodePaymentOrder findOrder(String tenantId, String outBillNo) {
        QrcodePaymentOrder order = TenantHelper.ignore(() -> orderMapper.selectOne(
            new LambdaQueryWrapper<QrcodePaymentOrder>()
                .eq(QrcodePaymentOrder::getTenantId, tenantId)
                .eq(QrcodePaymentOrder::getMchBillNo, outBillNo)
                .last("limit 1")));
        if (order == null) {
            throw new WxTransferCallbackException(400, "商户转账单号不存在");
        }
        return order;
    }

    private void validatePayment(TenantWeworkConfig config, QrcodePaymentOrder order,
                                 JSONObject data) {
        if (!QrcodeClaimLog.CHANNEL_WX_TRANSFER.equals(order.getChannel())) {
            throw new WxTransferCallbackException(400, "支付单不是新版商家转账通道");
        }
        String mchid = StringUtils.blankToDefault(data.getStr("mchid"), data.getStr("mch_id"));
        if (!Objects.equals(mchid, config.getMchId())
            || (StringUtils.isNotBlank(order.getMchId())
                && !Objects.equals(mchid, order.getMchId()))) {
            throw new WxTransferCallbackException(400, "回调商户号与支付单不一致");
        }
        String appid = data.getStr("appid");
        if (StringUtils.isBlank(order.getAppid()) || !Objects.equals(appid, order.getAppid())) {
            throw new WxTransferCallbackException(400, "回调 AppID 与支付单不一致");
        }
        Integer transferAmount = data.getInt("transfer_amount");
        if (transferAmount == null || !Objects.equals(transferAmount, order.getAmountFen())) {
            throw new WxTransferCallbackException(400, "回调金额与支付单不一致");
        }
    }

    private QrcodePaymentEvent recordEvent(JSONObject envelope, JSONObject data,
                                           String tenantId, String outBillNo) {
        String eventId = envelope.getStr("id");
        QrcodePaymentEvent existing = findEvent(tenantId, eventId);
        if (existing != null) {
            if (StringUtils.isNotBlank(existing.getMchBillNo())
                && !Objects.equals(existing.getMchBillNo(), outBillNo)) {
                throw new WxTransferCallbackException(400, "事件已绑定其他商户转账单号");
            }
            return existing;
        }
        LocalDateTime now = LocalDateTime.now();
        QrcodePaymentEvent event = new QrcodePaymentEvent();
        event.setTenantId(tenantId);
        event.setEventId(eventId);
        event.setEventType(StrUtil.maxLength(envelope.getStr("event_type"), 64));
        event.setMchBillNo(outBillNo);
        event.setChannelStatus(StrUtil.maxLength(data.getStr("state"), 40));
        event.setProcessStatus(QrcodePaymentEvent.PROCESS_RECEIVED);
        event.setCreateTime(now);
        event.setUpdateTime(now);
        try {
            TenantHelper.ignore(() -> eventMapper.insert(event));
            return event;
        } catch (DuplicateKeyException e) {
            QrcodePaymentEvent concurrent = findEvent(tenantId, eventId);
            if (concurrent == null) {
                throw e;
            }
            return concurrent;
        }
    }

    private QrcodePaymentEvent findEvent(String tenantId, String eventId) {
        return TenantHelper.ignore(() -> eventMapper.selectOne(
            new LambdaQueryWrapper<QrcodePaymentEvent>()
                .eq(QrcodePaymentEvent::getTenantId, tenantId)
                .eq(QrcodePaymentEvent::getEventId, eventId)
                .last("limit 1")));
    }

    private void markProcessed(Long eventId) {
        TenantHelper.ignore(() -> eventMapper.update(null, new LambdaUpdateWrapper<QrcodePaymentEvent>()
            .eq(QrcodePaymentEvent::getId, eventId)
            .set(QrcodePaymentEvent::getProcessStatus, QrcodePaymentEvent.PROCESS_PROCESSED)
            .set(QrcodePaymentEvent::getUpdateTime, LocalDateTime.now())));
    }
}

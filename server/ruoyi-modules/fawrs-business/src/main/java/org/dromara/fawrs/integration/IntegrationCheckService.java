package org.dromara.fawrs.integration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.billing.domain.FawrsPlatformConfig;
import org.dromara.fawrs.billing.mapper.FawrsPlatformConfigMapper;
import org.dromara.fawrs.integration.mp.MpPlatformService;
import org.dromara.fawrs.integration.mp.WechatMpPlatformService;
import org.dromara.fawrs.integration.ocr.BaiduOcrService;
import org.dromara.fawrs.integration.ocr.OcrService;
import org.dromara.fawrs.integration.pay.PayService;
import org.dromara.fawrs.integration.pay.WechatPayService;
import org.dromara.fawrs.integration.sms.AliyunSmsService;
import org.dromara.fawrs.integration.sms.SmsService;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.wechatopen.service.WechatOpenApiClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通道切换核查（M7）：逐通道健康检查，输出 OK / 501 / SKIP / FAIL + 原因
 * mock=轻量演练本通道；disabled=SKIP；真实 provider=凭证校验 + 最小真实调用（支付查证书/公众号取 token/短信可选实发/OCR 取 token/第三方平台取 component_token）
 * 永不抛异常：每通道独立捕获，结果供 deploy/channel-check.py 汇总
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntegrationCheckService {

    private final IntegrationProperties properties;
    private final ObjectProvider<PayService> payService;
    private final ObjectProvider<SmsService> smsService;
    private final ObjectProvider<OcrService> ocrService;
    private final ObjectProvider<MpPlatformService> mpService;
    private final ObjectProvider<WechatPayService> wechatPayService;
    private final ObjectProvider<AliyunSmsService> aliyunSmsService;
    private final ObjectProvider<BaiduOcrService> baiduOcrService;
    private final ObjectProvider<WechatMpPlatformService> wechatMpPlatformService;
    private final WechatOpenApiClient wechatOpenApiClient;
    private final FawrsPlatformConfigMapper platformConfigMapper;
    private final TenantWeworkConfigService tenantWeworkConfigService;

    /**
     * 全通道核查
     *
     * @param testPhone 可选：短信通道真实实发目标手机号
     */
    public List<Map<String, Object>> checkAll(String testPhone) {
        List<Map<String, Object>> channels = new ArrayList<>();
        channels.add(run("pay", properties.getPay().getProvider(), () -> checkPay()));
        channels.add(run("sms", properties.getSms().getProvider(), () -> checkSms(testPhone)));
        channels.add(run("mp", properties.getMp().getProvider(), this::checkMp));
        channels.add(run("ocr", properties.getOcr().getProvider(), this::checkOcr));
        channels.add(run("wechatopen", properties.getMp().getProvider(), this::checkWechatOpen));
        return channels;
    }

    /**
     * 租户级通道核查（M11-11.7）：活码领奖链路企业微信/客户联系/出款凭证。
     * Mock 仅在总开关允许时作为演示通道；真实配置不完整时不会自动降级。
     */
    public Map<String, Object> checkTenantWework(String tenantId) {
        TenantWeworkConfig config = tenantWeworkConfigService.getByTenant(tenantId);
        String provider = config == null ? TenantWeworkConfig.PROVIDER_MOCK : config.getProvider();
        return run("tenant-wework[" + tenantId + "]", provider, () -> {
            if (config == null || TenantWeworkConfig.PROVIDER_MOCK.equals(provider)) {
                if (!properties.isWechatMockAllowed()) {
                    throw new org.dromara.common.core.exception.ServiceException(
                        "演示企微/红包通道已禁用，请配置真实企业微信与出款凭证", 501);
                }
                return "mock 通道（活码领奖全程模拟发放，留空即降级）";
            }
            boolean msgReady = tenantWeworkConfigService.msgReady(config);
            boolean contactReady = tenantWeworkConfigService.contactReady(config);
            boolean payReady = tenantWeworkConfigService.redpackReady(config);
            if (!msgReady || !contactReady || !payReady) {
                List<String> problems = new ArrayList<>();
                if (!msgReady) {
                    problems.add("企微 OAuth/回调五要素不全");
                } else if (!contactReady) {
                    problems.add("客户联系接待成员未配置");
                }
                if (!payReady) {
                    List<String> missing = tenantWeworkConfigService.missingRedpackFields(config);
                    problems.add("出款要素缺失[" + (missing.isEmpty() ? "支付配置" : String.join(",", missing)) + "]");
                }
                throw new org.dromara.common.core.exception.ServiceException(
                    "企微领奖链路未完全就绪：" + String.join("；", problems) + "；不会自动降级 Mock", 501);
            }
            return "消息、客户联系与出款配置齐全（仅代表凭证完整；openid 归属、回调和真实付款需小额实测）";
        });
    }

    private String checkPay() {
        String provider = properties.getPay().getProvider();
        if ("wechat".equals(provider)) {
            return wechatPayService.getObject().checkLiveness();
        }
        // mock：下单 → 查单 轻量演练
        PayService pay = payService.getObject();
        String orderNo = "CHANNEL-CHECK-" + System.currentTimeMillis();
        String codeUrl = pay.createRechargeOrder("000000", orderNo, new BigDecimal("0.01"), "通道核查", null);
        String status = pay.queryOrderStatus(orderNo);
        if (StringUtils.isBlank(codeUrl)) {
            throw new IllegalStateException("mock 下单未返回 code_url");
        }
        return "mock 下单/查单成功（本地模拟，查单状态 " + status + "）";
    }

    private String checkSms(String testPhone) {
        String provider = properties.getSms().getProvider();
        if ("aliyun".equals(provider)) {
            String templateCode = configValue("notify.sms.tplcode.low_balance", "SMS_LOW_BALANCE");
            return aliyunSmsService.getObject().checkLiveness(testPhone, templateCode, Map.of("balance", "10", "threshold", "20"));
        }
        smsService.getObject().send("13800000000", "CHANNEL_CHECK", Map.of("balance", "10"));
        return "mock 发送成功（本地模拟，写日志即成功）";
    }

    private String checkMp() {
        String provider = properties.getMp().getProvider();
        if ("wechat".equals(provider)) {
            return wechatMpPlatformService.getObject().checkLiveness();
        }
        mpService.getObject().sendTemplateMessage("oMOCK_CHECK", "", Map.of("content", "通道核查"));
        return "mock 模板消息成功（本地模拟）";
    }

    private String checkOcr() {
        String provider = properties.getOcr().getProvider();
        if ("baidu".equals(provider)) {
            return baiduOcrService.getObject().checkLiveness();
        }
        ocrService.getObject().recognizeTag(new byte[]{1, 2, 3});
        return "mock 识别成功（本地模拟，固定样张结果）";
    }

    private String checkWechatOpen() {
        String provider = properties.getMp().getProvider();
        if ("wechat".equals(provider)) {
            // fetchComponentToken 内部顺序：先验 component 凭证（缺 → 501 指明键）→ 再验 ticket（缺 → 501 等待推送）
            wechatOpenApiClient.fetchComponentToken();
            boolean tplReady = org.dromara.common.core.utils.StringUtils.isNotBlank(properties.getMp().getWechat().getTemplateId());
            return "component_access_token 换取成功（第三方平台凭证 + ticket 有效）；"
                + (tplReady ? "代发代码管理就绪（templateId 已配）"
                : "代发代码管理未就绪（templateId 未配，不会伪造草稿或审核状态）");
        }
        if (!properties.isWechatMockAllowed()) {
            throw new org.dromara.common.core.exception.ServiceException(
                "第三方平台模拟通道已禁用，请配置真实 component 凭证", 501);
        }
        return "mock 授权/代发全流程可用（预授权→模拟授权→发布流水线）";
    }

    private Map<String, Object> run(String channel, String provider, java.util.concurrent.Callable<String> check) {
        long start = System.currentTimeMillis();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("channel", channel);
        result.put("provider", provider);
        try {
            if ("disabled".equals(provider)) {
                result.put("status", "SKIP");
                result.put("message", "通道已关闭（provider=disabled）");
            } else {
                result.put("status", "OK");
                result.put("message", check.call());
            }
        } catch (org.dromara.common.core.exception.ServiceException e) {
            result.put("status", e.getCode() != null && e.getCode() == 501 ? "501" : "FAIL");
            result.put("message", e.getMessage());
        } catch (Exception e) {
            result.put("status", "FAIL");
            result.put("message", e.getMessage());
        }
        result.put("latencyMs", System.currentTimeMillis() - start);
        return result;
    }

    private String configValue(String key, String defaultValue) {
        FawrsPlatformConfig config = platformConfigMapper.selectById(key);
        return config == null || config.getConfigValue() == null ? defaultValue : config.getConfigValue();
    }
}

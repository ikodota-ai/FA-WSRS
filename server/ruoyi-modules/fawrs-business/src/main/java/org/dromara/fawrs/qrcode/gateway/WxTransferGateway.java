package org.dromara.fawrs.qrcode.gateway;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.integration.IntegrationProperties;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Client;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Credentials;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Exception;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class WxTransferGateway implements RedpackGateway {

    public static final String TRANSFER_PATH = "/v3/fund-app/mch-transfer/transfer-bills";
    public static final String QUERY_PATH = TRANSFER_PATH + "/out-bill-no/";
    public static final String PRE_AUTH_PATH = TRANSFER_PATH + "/pre-transfer-with-authorization";
    public static final String AUTH_TRANSFER_PATH = TRANSFER_PATH + "/transfer";

    private static final Set<String> PENDING_STATES = Set.of(
        "ACCEPTED", "PROCESSING", "WAIT_USER_CONFIRM", "TRANSFERING", "CANCELING");
    private static final Set<String> FAILED_STATES = Set.of("FAIL", "CANCELLED", "CANCELED");
    private static final Set<String> UNCERTAIN_ERROR_CODES = Set.of(
        "SYSTEM_ERROR", "RATE_LIMIT_EXCEEDED", "FREQUENCY_LIMITED");

    private final TenantWeworkConfigService configService;
    private final WxPayV3Client client;
    private final IntegrationProperties properties;

    @Override
    public String channel() {
        return "wx_transfer";
    }

    @Override
    public RedpackResult send(RedpackCommand command) {
        if (StringUtils.isBlank(command.openid())) {
            return new RedpackResult(RedpackStatus.FAILED, null, "OPENID_MISSING",
                "领取用户 openid 尚未转换");
        }
        TenantWeworkConfig config = configService.getByTenant(command.tenantId());
        WxPayV3Credentials credentials = credentials(config);
        Map<String, Object> request = transferRequest(command, config);
        String path = sendPath(command);
        try {
            JSONObject response = client.post(credentials, path, request);
            return mapResult(response);
        } catch (ServiceException e) {
            throw e;
        } catch (WxPayV3Exception e) {
            if (e.isUncertain() || e.getHttpStatus() >= 500
                || UNCERTAIN_ERROR_CODES.contains(e.getCode())) {
                return unknown(e.getCode(), e.getMessage());
            }
            return new RedpackResult(RedpackStatus.FAILED, null,
                StrUtil.maxLength(StringUtils.blankToDefault(e.getCode(), "WX_TRANSFER_ERROR"), 64),
                StrUtil.maxLength(e.getMessage(), 500), null, null, null);
        } catch (Exception e) {
            return unknown("SEND_EXCEPTION", StrUtil.maxLength(e.getMessage(), 200));
        }
    }

    @Override
    public RedpackResult query(RedpackCommand command) {
        try {
            TenantWeworkConfig config = configService.getByTenant(command.tenantId());
            WxPayV3Credentials credentials = credentials(config);
            String encodedBillNo = URLEncoder.encode(command.mchBillNo(), StandardCharsets.UTF_8)
                .replace("+", "%20");
            JSONObject response = client.get(credentials, QUERY_PATH + encodedBillNo);
            return mapResult(response);
        } catch (Exception e) {
            return unknown("QUERY_EXCEPTION", StrUtil.maxLength(e.getMessage(), 200));
        }
    }

    private Map<String, Object> transferRequest(RedpackCommand command, TenantWeworkConfig config) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("appid", command.appid() == null ? config.getTransferAppid() : command.appid());
        request.put("out_bill_no", command.mchBillNo());
        request.put("transfer_scene_id", config.getTransferSceneId());
        request.put("openid", command.openid());
        request.put("transfer_amount", command.amountFen());
        request.put("transfer_remark", StrUtil.maxLength(StringUtils.blankToDefault(
            command.activityName(), "扫码领奖"), 32));
        request.put("notify_url", notifyUrl(command.tenantId()));
        if (StringUtils.isNotBlank(command.outAuthorizationNo())
            && TenantWeworkConfig.TRANSFER_MODE_AUTO.equals(command.transferMode())) {
            request.put("out_authorization_no", command.outAuthorizationNo());
        }
        Object sceneReports = sceneReports(config.getTransferSceneReport());
        if (sceneReports != null) {
            request.put("transfer_scene_report_infos", sceneReports);
        }
        return request;
    }

    private String sendPath(RedpackCommand command) {
        if (!TenantWeworkConfig.TRANSFER_MODE_AUTO.equals(command.transferMode())) {
            return TRANSFER_PATH;
        }
        return command.authorizationConfirmed() ? AUTH_TRANSFER_PATH : PRE_AUTH_PATH;
    }

    private Object sceneReports(String json) {
        if (StringUtils.isBlank(json)) {
            return null;
        }
        Object parsed = JSONUtil.parse(json);
        if (parsed instanceof JSONObject object && object.containsKey("transfer_scene_report_infos")) {
            return object.get("transfer_scene_report_infos");
        }
        return parsed;
    }

    private String notifyUrl(String tenantId) {
        String claimBase = properties.getQrcode().getClaimBaseUrl();
        try {
            URI uri = URI.create(claimBase);
            if (StringUtils.isNotBlank(uri.getScheme()) && StringUtils.isNotBlank(uri.getHost())) {
                String port = uri.getPort() > 0 ? ":" + uri.getPort() : "";
                return uri.getScheme() + "://" + uri.getHost() + port
                    + "/fawrs/qrcode/wx-transfer/callback/" + tenantId;
            }
        } catch (Exception ignored) {
            throw new ServiceException("无法根据领奖地址生成微信支付回调地址，请检查 claimBaseUrl");
        }
        throw new ServiceException("无法根据领奖地址生成微信支付回调地址，请检查 claimBaseUrl");
    }

    private WxPayV3Credentials credentials(TenantWeworkConfig config) {
        if (config == null) {
            throw new ServiceException("新版商家转账配置不存在");
        }
        return new WxPayV3Credentials(config.getMchId(), config.getMerchantCertSerial(),
            configService.merchantPrivateKeyOf(config), configService.apiV3KeyOf(config),
            config.getWechatpayPublicKeyId(), configService.wechatpayPublicKeyOf(config));
    }

    private RedpackResult mapResult(JSONObject response) {
        String state = response.getStr("state");
        String channelOrderNo = response.getStr("transfer_bill_no");
        String packageInfo = response.getStr("package_info");
        String authorizationId = response.getStr("authorization_id");
        if ("SUCCESS".equals(state)) {
            return new RedpackResult(RedpackStatus.SUCCESS, channelOrderNo, null, null,
                state, packageInfo, authorizationId);
        }
        if (FAILED_STATES.contains(state)) {
            String reason = StringUtils.blankToDefault(response.getStr("fail_reason"), "微信转账已终止");
            return new RedpackResult(RedpackStatus.FAILED, channelOrderNo, state,
                StrUtil.maxLength(reason, 500), state, packageInfo, authorizationId);
        }
        if (PENDING_STATES.contains(state)) {
            return new RedpackResult(RedpackStatus.PENDING, channelOrderNo, null, null,
                state, packageInfo, authorizationId);
        }
        return unknown(StringUtils.blankToDefault(state, "UNKNOWN_STATE"),
            "渠道状态未知，继续按原商户单号查询", state, packageInfo, authorizationId);
    }

    private RedpackResult unknown(String code, String reason) {
        return unknown(code, reason, null, null, null);
    }

    private RedpackResult unknown(String code, String reason, String channelStatus,
                                  String packageInfo, String authorizationId) {
        return new RedpackResult(RedpackStatus.UNKNOWN, null,
            StrUtil.maxLength(StringUtils.blankToDefault(code, "UNKNOWN"), 64),
            StrUtil.maxLength(StringUtils.blankToDefault(reason, "转账结果未知"), 500),
            channelStatus, packageInfo, authorizationId);
    }
}

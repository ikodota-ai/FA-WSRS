package org.dromara.fawrs.commission.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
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
public class WxPayStaffTransferGateway implements StaffWxTransferGateway {

    public static final String TRANSFER_PATH = "/v3/fund-app/mch-transfer/transfer-bills";
    public static final String QUERY_PATH = TRANSFER_PATH + "/out-bill-no/";

    private static final Set<String> PENDING_STATES = Set.of(
        "ACCEPTED", "PROCESSING", "WAIT_USER_CONFIRM", "TRANSFERING", "CANCELING");
    private static final Set<String> FAILED_STATES = Set.of("FAIL", "CANCELLED", "CANCELED");
    private static final Set<String> UNCERTAIN_ERROR_CODES = Set.of(
        "SYSTEM_ERROR", "RATE_LIMIT_EXCEEDED", "FREQUENCY_LIMITED");

    private final TenantWeworkConfigService configService;
    private final StaffCommissionConfigService commissionConfigService;
    private final WxPayV3Client client;
    private final IntegrationProperties properties;

    @Override
    public Result send(StaffPayoutOrder order, String openid, String sceneId) {
        TenantWeworkConfig config = configService.getByTenant(order.getTenantId());
        WxPayV3Credentials credentials = credentials(config);
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("appid", order.getAppid());
        request.put("out_bill_no", order.getPayoutNo());
        request.put("transfer_scene_id", sceneId);
        request.put("openid", openid);
        request.put("transfer_amount", order.getAmountFen());
        request.put("transfer_remark", "店员佣金");
        request.put("notify_url", notifyUrl(order.getTenantId()));
        Object reports = sceneReports(order.getTenantId());
        if (reports != null) {
            request.put("transfer_scene_report_infos", reports);
        }
        try {
            return mapResult(order, client.post(credentials, TRANSFER_PATH, request));
        } catch (WxPayV3Exception e) {
            if (e.isUncertain() || e.getHttpStatus() >= 500
                || UNCERTAIN_ERROR_CODES.contains(e.getCode())) {
                return unknown(order, e.getCode(), e.getMessage());
            }
            return failed(order, e.getCode(), e.getMessage());
        } catch (Exception e) {
            return unknown(order, "SEND_EXCEPTION", e.getMessage());
        }
    }

    @Override
    public Result query(StaffPayoutOrder order) {
        try {
            TenantWeworkConfig config = configService.getByTenant(order.getTenantId());
            WxPayV3Credentials credentials = credentials(config);
            String billNo = URLEncoder.encode(order.getPayoutNo(), StandardCharsets.UTF_8)
                .replace("+", "%20");
            JSONObject response = client.get(credentials, QUERY_PATH + billNo);
            return mapResult(order, response);
        } catch (WxPayV3Exception e) {
            if (e.getHttpStatus() == 404 || "NOT_FOUND".equals(e.getCode())
                || "BILL_NOT_EXIST".equals(e.getCode())) {
                return failed(order, e.getCode(), e.getMessage());
            }
            return unknown(order, e.getCode(), e.getMessage());
        } catch (Exception e) {
            return unknown(order, "QUERY_EXCEPTION", e.getMessage());
        }
    }

    private Result mapResult(StaffPayoutOrder order, JSONObject response) {
        String state = response.getStr("state");
        String channelOrderNo = response.getStr("transfer_bill_no");
        Integer amount = response.getInt("transfer_amount", order.getAmountFen());
        String appid = StringUtils.blankToDefault(response.getStr("appid"), order.getAppid());
        String mchId = StringUtils.blankToDefault(response.getStr("mchid"),
            StringUtils.blankToDefault(response.getStr("mch_id"), order.getMchId()));
        if ("SUCCESS".equals(state)) {
            return new Result(State.SUCCESS, channelOrderNo, state, null, null,
                amount, appid, mchId);
        }
        if (FAILED_STATES.contains(state)) {
            return failed(order, state, StringUtils.blankToDefault(
                response.getStr("fail_reason"), "微信转账已终止"));
        }
        if (PENDING_STATES.contains(state)) {
            return new Result(State.PENDING, channelOrderNo, state, null, null,
                amount, appid, mchId);
        }
        return unknown(order, StringUtils.blankToDefault(state, "UNKNOWN_STATE"),
            "渠道状态未知，继续按原商户单号查询");
    }

    private Result failed(StaffPayoutOrder order, String code, String reason) {
        return new Result(State.FAILED, null, null,
            StrUtil.maxLength(StringUtils.blankToDefault(code, "WX_TRANSFER_ERROR"), 64),
            StrUtil.maxLength(reason, 500), order.getAmountFen(), order.getAppid(), order.getMchId());
    }

    private Result unknown(StaffPayoutOrder order, String code, String reason) {
        return new Result(State.UNKNOWN, null, null,
            StrUtil.maxLength(StringUtils.blankToDefault(code, "UNKNOWN"), 64),
            StrUtil.maxLength(reason, 500), order.getAmountFen(), order.getAppid(), order.getMchId());
    }

    private WxPayV3Credentials credentials(TenantWeworkConfig config) {
        if (config == null) {
            throw new ServiceException("新版商家转账配置不存在");
        }
        return new WxPayV3Credentials(config.getMchId(), config.getMerchantCertSerial(),
            configService.merchantPrivateKeyOf(config), configService.apiV3KeyOf(config),
            config.getWechatpayPublicKeyId(), configService.wechatpayPublicKeyOf(config));
    }

    private Object sceneReports(String tenantId) {
        String json = commissionConfigService.get(tenantId).getWxSceneReport();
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
                    + "/fawrs/commission/wx-transfer/callback/" + tenantId;
            }
        } catch (Exception ignored) {
            // 统一转换为下面的配置错误。
        }
        throw new ServiceException("无法根据领奖地址生成店员转账回调地址，请检查 claimBaseUrl");
    }

}

package org.dromara.fawrs.commission.service;

import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.commission.domain.StaffCommissionConfig;
import org.dromara.fawrs.commission.domain.StaffPayoutOrder;
import org.dromara.fawrs.commission.domain.StaffReceiveBinding;
import org.dromara.fawrs.commission.dto.CommissionPayoutBody;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.service.TenantWeworkConfigService;
import org.dromara.fawrs.qrcode.wxpay.WxPayV3Exception;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
@Service
@RequiredArgsConstructor
public class StaffWxPayoutService {

    private final CommissionPayoutService payoutService;
    private final StaffPayoutStateService stateService;
    private final StaffCommissionConfigService configService;
    private final StaffReceiveBindingService bindingService;
    private final TenantWeworkConfigService weworkConfigService;
    private final StaffWxTransferGateway gateway;

    public StaffPayoutOrder create(String tenantId, CommissionPayoutBody body,
                                   Long operatorId, String operatorName, LocalDateTime now) {
        validateBody(body);
        StaffPayoutOrder existing = payoutService.findRequest(tenantId, body.requestNo());
        if (existing != null) {
            return existing;
        }
        if (!StaffCommissionConfig.CHANNEL_WX_TRANSFER.equals(body.channel())) {
            throw new ServiceException("请选择微信商家转账通道");
        }

        StaffCommissionConfig config = configService.get(tenantId);
        if (!configService.selectedChannels(config.getChannels())
            .contains(StaffCommissionConfig.CHANNEL_WX_TRANSFER)) {
            throw new ServiceException("微信商家转账渠道尚未在佣金设置中启用");
        }
        if (StringUtils.isBlank(config.getWxSceneId())) {
            throw new ServiceException("请先配置店员佣金独立转账场景 ID");
        }

        TenantWeworkConfig weworkConfig = weworkConfigService.getByTenant(tenantId);
        validateMerchantConfig(weworkConfig);
        String appid = weworkConfig.getTransferAppid();
        StaffReceiveBinding binding = bindingService.requireBinding(tenantId, body.salespersonId(), appid);
        String openid = bindingService.requireOpenid(tenantId, body.salespersonId(), appid);

        StaffPayoutOrder order = payoutService.prepareWx(tenantId, body, binding, appid,
            weworkConfig.getMchId(), operatorId, operatorName, now);
        if (order.getId() == null || order.getStatus() == null) {
            return order;
        }
        if (StaffPayoutOrder.STATUS_SUCCESS.equals(order.getStatus())
            || StaffPayoutOrder.STATUS_FAILED.equals(order.getStatus())) {
            return order;
        }

        StaffWxTransferGateway.Result result;
        try {
            result = gateway.send(order, openid, config.getWxSceneId());
        } catch (WxPayV3Exception e) {
            result = e.isUncertain()
                ? unknown(e.getCode(), e.getMessage())
                : failed(e.getCode(), e.getMessage());
        } catch (ServiceException e) {
            result = failed("SEND_PRECHECK", e.getMessage());
        } catch (Exception e) {
            result = unknown("SEND_EXCEPTION", e.getMessage());
        }
        return stateService.apply(order.getId(), result, false, now);
    }

    public StaffPayoutOrder sync(String tenantId, Long payoutId, LocalDateTime now) {
        StaffPayoutOrder order = payoutService.requireOrder(tenantId, payoutId);
        if (isTerminal(order)) {
            return order;
        }
        StaffWxTransferGateway.Result result;
        try {
            result = gateway.query(order);
        } catch (Exception e) {
            result = unknown("QUERY_EXCEPTION", e.getMessage());
        }
        return stateService.apply(order.getId(), result, true, now);
    }

    public StaffPayoutOrder syncByPayoutNo(String tenantId, String payoutNo, LocalDateTime now) {
        StaffPayoutOrder order = requireByPayoutNo(tenantId, payoutNo);
        return sync(tenantId, order.getId(), now);
    }

    public StaffPayoutOrder requireByPayoutNo(String tenantId, String payoutNo) {
        if (StringUtils.isBlank(payoutNo) || !payoutNo.startsWith("SP")) {
            throw new ServiceException("店员佣金付款单不存在", 404);
        }
        return payoutService.requireByPayoutNo(tenantId, payoutNo);
    }

    private void validateBody(CommissionPayoutBody body) {
        if (body == null || body.salespersonId() == null
            || body.commissionIds() == null || body.commissionIds().isEmpty()) {
            throw new ServiceException("请选择店员和待付款佣金");
        }
        if (StringUtils.isBlank(body.requestNo())) {
            throw new ServiceException("请求号不能为空");
        }
    }

    private void validateMerchantConfig(TenantWeworkConfig config) {
        if (config == null || !TenantWeworkConfig.PROVIDER_WX_TRANSFER.equals(config.getProvider())) {
            throw new ServiceException("请先在企微凭证中启用并完成新版微信商家转账配置");
        }
        if (StringUtils.isAnyBlank(config.getTransferAppid(), config.getMchId())) {
            throw new ServiceException("微信商家转账 AppID 和商户号不能为空");
        }
        boolean missing = StringUtils.isAnyBlank(config.getApiV3KeyEnc(),
            config.getMerchantPrivateKeyEnc(), config.getMerchantCertSerial(),
            config.getWechatpayPublicKeyId(), config.getWechatpayPublicKeyEnc());
        if (missing) {
            throw new ServiceException("微信商家转账证书、APIv3 密钥或微信支付公钥尚未配置完整");
        }
    }

    private boolean isTerminal(StaffPayoutOrder order) {
        return StaffPayoutOrder.STATUS_SUCCESS.equals(order.getStatus())
            || StaffPayoutOrder.STATUS_FAILED.equals(order.getStatus());
    }

    private StaffWxTransferGateway.Result failed(String code, String reason) {
        return new StaffWxTransferGateway.Result(StaffWxTransferGateway.State.FAILED,
            null, null, code, reason, null, null, null);
    }

    private StaffWxTransferGateway.Result unknown(String code, String reason) {
        return new StaffWxTransferGateway.Result(StaffWxTransferGateway.State.UNKNOWN,
            null, null, code, reason, null, null, null);
    }
}

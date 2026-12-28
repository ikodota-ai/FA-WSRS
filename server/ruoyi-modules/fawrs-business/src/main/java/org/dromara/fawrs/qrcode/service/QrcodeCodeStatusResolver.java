package org.dromara.fawrs.qrcode.service;

import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.qrcode.domain.QrcodeDisplayStatus;
import org.dromara.fawrs.qrcode.domain.QrcodePaymentOrder;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.springframework.stereotype.Service;

/**
 * 统一解释原始码状态、退货标记和支付在途状态。
 */
@Service
public class QrcodeCodeStatusResolver {

    public record ClaimStatusView(QrcodeDisplayStatus status, String reason,
                                  boolean claimable, boolean ownerOnlyAmount) {
    }

    public ClaimStatusView resolve(QrcodeUniqueCode code, QrcodePaymentOrder activeOrder) {
        if (code == null) {
            return new ClaimStatusView(QrcodeDisplayStatus.WAIT_REPORT,
                "溯源码不存在", false, false);
        }
        if (activeOrder != null && code.getCurrentCycleId() != null && activeOrder.getCycleId() != null
            && !code.getCurrentCycleId().equals(activeOrder.getCycleId())) {
            activeOrder = null;
        }
        boolean returned = "1".equals(code.getReturnFlag());
        boolean paid = activeOrder != null && QrcodePaymentOrder.STATUS_SUCCESS.equals(activeOrder.getStatus());
        if (QrcodeUniqueCode.STATUS_CLAIMED.equals(code.getStatus()) || paid) {
            return returned
                ? new ClaimStatusView(QrcodeDisplayStatus.CLAIMED_RETURNED,
                    "已领取；该商品已退货", false, true)
                : new ClaimStatusView(QrcodeDisplayStatus.CLAIMED,
                    "该奖品已领取", false, true);
        }
        if (QrcodeUniqueCode.STATUS_REPORTED.equals(code.getStatus())) {
            if (hasActivePayment(code, activeOrder)) {
                return new ClaimStatusView(QrcodeDisplayStatus.CLAIMING,
                    "奖励领取中或支付结果待确认", false, true);
            }
            return new ClaimStatusView(QrcodeDisplayStatus.WAIT_CLAIM,
                "门店已登记，可领取奖励", true, false);
        }
        if (returned) {
            return new ClaimStatusView(QrcodeDisplayStatus.RETURNED,
                "该商品已退货，暂不可领取", false, false);
        }
        return new ClaimStatusView(QrcodeDisplayStatus.WAIT_REPORT,
            "已登记，等待门店登记销售", false, false);
    }

    private boolean hasActivePayment(QrcodeUniqueCode code, QrcodePaymentOrder activeOrder) {
        if (StringUtils.isNotBlank(code.getClaimInflightNo())) {
            return true;
        }
        if (activeOrder == null) {
            return false;
        }
        return QrcodePaymentOrder.STATUS_PROCESSING.equals(activeOrder.getStatus())
            || QrcodePaymentOrder.STATUS_UNKNOWN.equals(activeOrder.getStatus());
    }
}

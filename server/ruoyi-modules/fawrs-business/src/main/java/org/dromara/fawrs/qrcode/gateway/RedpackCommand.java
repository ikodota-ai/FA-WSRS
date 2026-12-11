package org.dromara.fawrs.qrcode.gateway;

public record RedpackCommand(String tenantId, String externalUserid, String openid,
                            String mchBillNo, int amountFen, String activityName) {
}

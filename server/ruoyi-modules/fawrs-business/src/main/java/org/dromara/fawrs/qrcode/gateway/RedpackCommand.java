package org.dromara.fawrs.qrcode.gateway;

public record RedpackCommand(String tenantId, String externalUserid, String openid,
                            String mchBillNo, int amountFen, String activityName,
                            String channel, String transferMode, String appid,
                            String outAuthorizationNo, boolean authorizationConfirmed) {

    public RedpackCommand(String tenantId, String externalUserid, String openid,
                          String mchBillNo, int amountFen, String activityName) {
        this(tenantId, externalUserid, openid, mchBillNo, amountFen, activityName,
            null, null, null, null, false);
    }

    public RedpackCommand(String tenantId, String externalUserid, String openid,
                          String mchBillNo, int amountFen, String activityName,
                          String channel, String transferMode, String appid,
                          String outAuthorizationNo) {
        this(tenantId, externalUserid, openid, mchBillNo, amountFen, activityName,
            channel, transferMode, appid, outAuthorizationNo, false);
    }

    public boolean authorizationNoPresent() {
        return outAuthorizationNo != null && !outAuthorizationNo.isBlank();
    }
}

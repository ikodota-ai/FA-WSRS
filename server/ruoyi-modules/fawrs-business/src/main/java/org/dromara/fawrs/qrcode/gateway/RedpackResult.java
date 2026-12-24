package org.dromara.fawrs.qrcode.gateway;

public record RedpackResult(RedpackStatus status, String channelOrderNo,
                            String failCode, String failReason, String channelStatus,
                            String packageInfo, String authorizationId) {

    public RedpackResult(RedpackStatus status, String channelOrderNo,
                         String failCode, String failReason) {
        this(status, channelOrderNo, failCode, failReason, null, null, null);
    }
}

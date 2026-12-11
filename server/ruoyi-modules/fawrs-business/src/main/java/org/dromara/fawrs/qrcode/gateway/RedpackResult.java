package org.dromara.fawrs.qrcode.gateway;

public record RedpackResult(RedpackStatus status, String channelOrderNo,
                            String failCode, String failReason) {
}

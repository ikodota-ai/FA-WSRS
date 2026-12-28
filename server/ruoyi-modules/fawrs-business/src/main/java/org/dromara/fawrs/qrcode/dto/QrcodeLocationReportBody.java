package org.dromara.fawrs.qrcode.dto;

import java.math.BigDecimal;

/**
 * 匿名定位上报参数。租户、活动、周期、绑定和顾客均由服务端派生。
 */
public record QrcodeLocationReportBody(String c, String s, String token, String uid,
                                       String status, BigDecimal latitude, BigDecimal longitude,
                                       Integer accuracy, String failReason) {
}

package org.dromara.fawrs.qrcode.wxpay;

public class WxPayV3Exception extends RuntimeException {

    private final int httpStatus;
    private final String code;
    private final boolean uncertain;

    public WxPayV3Exception(String message, int httpStatus, String code, boolean uncertain) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.uncertain = uncertain;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getCode() {
        return code;
    }

    public boolean isUncertain() {
        return uncertain;
    }
}

package org.dromara.fawrs.qrcode.service;

public class WxTransferCallbackException extends RuntimeException {

    private final int httpStatus;

    public WxTransferCallbackException(int httpStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public WxTransferCallbackException(int httpStatus, String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}

package org.dromara.fawrs.integration.erp;

/**
 * ERP 对接异常（推送失败不阻塞门店业务，由调用方捕获留痕）
 */
public class ErpException extends RuntimeException {

    public ErpException(String message) {
        super(message);
    }

    public ErpException(String message, Throwable cause) {
        super(message, cause);
    }
}

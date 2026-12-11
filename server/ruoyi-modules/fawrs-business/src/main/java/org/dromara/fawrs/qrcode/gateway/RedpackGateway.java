package org.dromara.fawrs.qrcode.gateway;

public interface RedpackGateway {

    /** 通道标识（claim_log.channel：wework_redpack/wx_transfer/mock） */
    String channel();

    RedpackResult send(RedpackCommand command);

    RedpackResult query(RedpackCommand command);
}

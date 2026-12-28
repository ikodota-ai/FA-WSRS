package org.dromara.fawrs.commission.service;

import org.dromara.fawrs.commission.domain.StaffPayoutOrder;

public interface StaffWxTransferGateway {

    Result send(StaffPayoutOrder order, String openid, String sceneId);

    Result query(StaffPayoutOrder order);

    enum State {
        SUCCESS,
        PENDING,
        FAILED,
        UNKNOWN
    }

    record Result(
        State state,
        String channelOrderNo,
        String channelStatus,
        String failCode,
        String failReason,
        Integer amountFen,
        String appid,
        String mchId
    ) {
    }
}

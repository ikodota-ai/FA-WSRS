package org.dromara.fawrs.qrcode.dto;

import lombok.Data;

import java.util.List;

/** 支付单创建前的领奖归属补录/改派请求。 */
@Data
public class QrcodeClaimOwnerBody {

    private List<Long> codeIds;
    private String reportOrderNo;
    private Long claimSalespersonId;
    private String reason;
}

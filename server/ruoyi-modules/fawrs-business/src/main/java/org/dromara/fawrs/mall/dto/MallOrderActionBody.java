package org.dromara.fawrs.mall.dto;

import lombok.Data;

@Data
public class MallOrderActionBody {

    private String reason;
    private Integer orderedQty;
}

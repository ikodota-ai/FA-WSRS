package org.dromara.fawrs.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 门店退货验码入参。 */
@Data
public class SaleReturnScanBody {

    @NotNull(message = "原销售单不能为空")
    private Long orderId;

    @NotBlank(message = "扫码内容不能为空")
    private String content;
}

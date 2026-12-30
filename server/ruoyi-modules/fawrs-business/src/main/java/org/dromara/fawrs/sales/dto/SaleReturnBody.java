package org.dromara.fawrs.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 退货/作废入参（幂等：requestId 唯一）
 */
@Data
public class SaleReturnBody {

    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    @NotNull(message = "原销售单不能为空")
    private Long orderId;

    /** 企业仓库退货时由请求带入；普通门店不传 */
    private Long warehouseId;

    /** 类型：partial 部分退 / void 整单作废 */
    @NotBlank(message = "退货类型不能为空")
    private String type;

    private String reason;

    /** 部分退明细（type=partial 必填；void 忽略） */
    private List<ItemInput> items;

    @Data
    public static class ItemInput {
        @NotNull(message = "明细id不能为空")
        private Long orderItemId;
        @NotNull(message = "退货数量不能为空")
        private Integer qty;
    /** 本次退回的具体溯源码；新订单的有码明细必填 */
    private List<String> traceCodes;
    }
}

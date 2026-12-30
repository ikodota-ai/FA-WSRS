package org.dromara.fawrs.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class WarehouseReturnScanBody {

    @NotNull(message = "请选择仓库")
    private Long warehouseId;

    @NotBlank(message = "扫码内容不能为空")
    private String content;
}

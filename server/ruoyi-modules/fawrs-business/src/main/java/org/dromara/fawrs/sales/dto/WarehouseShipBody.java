package org.dromara.fawrs.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class WarehouseShipBody {

    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    @NotNull(message = "请选择发货仓库")
    private Long warehouseId;

    @NotEmpty(message = "请至少扫描一枚溯源码")
    private List<String> contents;
}

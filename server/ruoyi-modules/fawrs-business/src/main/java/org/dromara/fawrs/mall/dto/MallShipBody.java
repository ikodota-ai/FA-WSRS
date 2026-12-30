package org.dromara.fawrs.mall.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class MallShipBody {

    @NotBlank(message = "requestId 不能为空")
    @Size(max = 64, message = "requestId 不能超过 64 个字符")
    private String requestId;

    @NotNull(message = "请选择发货仓库")
    private Long warehouseId;

    @NotEmpty(message = "请至少扫描一枚溯源码")
    private List<String> contents;

    private Boolean override;

    @Size(max = 500, message = "异常原因不能超过 500 个字符")
    private String overrideReason;
}

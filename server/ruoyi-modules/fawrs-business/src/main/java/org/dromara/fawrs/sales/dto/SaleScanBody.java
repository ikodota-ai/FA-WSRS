package org.dromara.fawrs.sales.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 门店端扫码解析入参（普通条码 / 活码URL 分流）
 */
@Data
public class SaleScanBody {

    /** 扫码原始串（普通商品条码 或 活码URL ?c=&s=） */
    @NotBlank(message = "扫码内容不能为空")
    private String content;
}

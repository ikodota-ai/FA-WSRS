package org.dromara.fawrs.sales.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import org.dromara.common.core.utils.StringUtils;

import java.util.List;

/**
 * 报销售提交入参（扫码/OCR 共用）
 */
@Data
public class SaleSubmitBody {

    /** 幂等键（客户端生成 uuid，租户内唯一；重复提交返回原单） */
    @NotBlank(message = "requestId 不能为空")
    private String requestId;

    /** 来源：scan扫码/ocr */
    private String source = "scan";

    /** 明细（同条码服务端自动合并） */
    @NotEmpty(message = "销售明细不能为空")
    private List<ItemInput> items;

    /** 营业员id列表（可多选；店员身份时自动含当前店员） */
    private List<Long> salespersonIds;

    @Data
    public static class ItemInput {
        @NotBlank(message = "条码不能为空")
        private String barcode;
        private Integer qty;

        /** OCR 草稿字段（条码未建档时兜底建档用；人工核对后随单提交） */
        private String productCode;
        private String productName;
        private String colorName;
        private String sizeName;
        private String retailPrice;
        /** OCR 原图存储路径（备查） */
        private String ocrImage;

        /** 活码唯一值列表（一物一码；数量须=qty，提交后整单翻「已上报」） */
        private java.util.List<String> uniqueValues;

        public boolean hasDraft() {
            return StringUtils.isNotBlank(productName) && StringUtils.isNotBlank(colorName)
                && StringUtils.isNotBlank(sizeName) && StringUtils.isNotBlank(retailPrice);
        }
    }
}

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

    /** 商家代报时必填；店员/店长忽略客户端门店 */
    private Long storeId;

    /** 本次领奖归属员工；店员强制本人，店长未选时使用店长账号默认档案 */
    private Long claimSalespersonId;

    @Data
    public static class ItemInput {
        /** 厂家条码；无码补报时与 skuId 至少一个非空 */
        private String barcode;
        /** 溯源码命中的 SKU；新客户端优先使用该字段定位商品 */
        private Long skuId;
        private Integer qty;

        /** OCR 草稿字段（条码未建档时兜底建档用；人工核对后随单提交） */
        private String productCode;
        private String productName;
        private String colorName;
        private String sizeName;
        private String retailPrice;
        /** OCR 原图存储路径（备查） */
        private String ocrImage;

        /** 溯源码列表（一物一码；数量须=qty） */
        private java.util.List<String> traceCodes;
        /** 旧版活码唯一值字段，作为 traceCodes 的兼容别名 */
        private java.util.List<String> uniqueValues;

        public boolean hasDraft() {
            return StringUtils.isNotBlank(productName) && StringUtils.isNotBlank(colorName)
                && StringUtils.isNotBlank(sizeName) && StringUtils.isNotBlank(retailPrice);
        }
    }
}

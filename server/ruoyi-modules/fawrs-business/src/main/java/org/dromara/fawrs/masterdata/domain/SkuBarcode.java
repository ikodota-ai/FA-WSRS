package org.dromara.fawrs.masterdata.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * SKU条码（一 SKU N 码，Code128/EAN-13）
 */
@Data
@TableName("sku_barcode")
public class SkuBarcode {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private Long skuId;
    private String barcode;
    /** 码制(code128/ean13) */
    private String barcodeType;
    /** 是否主条码（0否 1是） */
    private String isPrimary;
    private LocalDateTime createTime;
}

package org.dromara.fawrs.report;

import cn.idev.excel.annotation.ExcelProperty;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 销售单导出 VO（FastExcel）
 */
@Data
public class SaleOrderExportVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @ExcelProperty("销售单号")
    private String orderNo;

    @ExcelProperty("门店")
    private String storeName;

    @ExcelProperty("业务日期")
    private String bizDate;

    @ExcelProperty("状态")
    private String status;

    @ExcelProperty("来源")
    private String source;

    @ExcelProperty("销售件数")
    private Integer totalQty;

    @ExcelProperty("已退件数")
    private Integer returnedQty;

    @ExcelProperty("净件数")
    private Integer netQty;

    @ExcelProperty("销售金额")
    private BigDecimal totalAmount;

    @ExcelProperty("提交时间")
    private String createTime;
}

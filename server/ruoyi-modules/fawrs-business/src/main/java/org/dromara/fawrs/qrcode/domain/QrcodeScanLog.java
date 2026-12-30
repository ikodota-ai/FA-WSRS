package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 活码扫码记录（正常+异常全留痕）
 */
@Data
@TableName("qrcode_scan_log")
public class QrcodeScanLog {

    /** 场景：门店报销售 */
    public static final String SCENE_STORE_REPORT = "store_report";
    /** 场景：企业仓库发货扫码 */
    public static final String SCENE_WAREHOUSE_SHIP = "warehouse_ship";
    /** 场景：企业仓库退货验码 */
    public static final String SCENE_WAREHOUSE_RETURN = "warehouse_return";
    /** 场景：顾客领奖页 */
    public static final String SCENE_CLAIM = "claim";
    /** 结果：正常 */
    public static final String RESULT_NORMAL = "normal";
    /** 结果：异常 */
    public static final String RESULT_ABNORMAL = "abnormal";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 匹配的唯一码id（非法码为空） */
    private Long codeId;
    /** 扫码时最新销售周期id */
    private Long cycleId;
    private Long customerId;
    /** 唯一值（解析成功时） */
    private String uniqueValue;
    /** 扫码原始串 */
    private String rawValue;
    /** 场景（store_report/claim） */
    private String scene;
    /** 结果（normal/abnormal） */
    private String result;
    /** 异常原因 */
    private String reason;
    /** 扫码人类型（staff店员/anonymous匿名/wework企微用户） */
    private String scannerType;
    /** 扫码人标识（店员id/企微external_userid脱敏） */
    private String scannerId;
    private String ip;
    private String userAgent;
    private LocalDateTime createTime;
}

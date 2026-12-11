package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("qrcode_print_template")
public class QrcodePrintTemplate {

    public static final String LAYOUT_QR_LEFT = "qr_left";
    public static final String LAYOUT_QR_TOP = "qr_top";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    private String name;
    private BigDecimal widthMm;
    private BigDecimal heightMm;
    private BigDecimal marginMm;
    private BigDecimal qrSizeMm;
    private String layout;
    private BigDecimal fontSizePt;
    private String showFields;
    private String designJson;
    private String footerText;
    private String isDefault;
    private Long createBy;
    private LocalDateTime createTime;
    private Long updateBy;
    private LocalDateTime updateTime;
}

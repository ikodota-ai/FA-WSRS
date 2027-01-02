package org.dromara.fawrs.wechatopen.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户品牌配置（代发小程序品牌化）
 */
@Data
@TableName("tenant_brand")
public class TenantBrand {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 品牌名称 */
    private String brandName;
    /** 品牌 Logo URL */
    private String logo;
    /** 主题色 */
    private String themeColor;
    /** 移动端风格模板 */
    private String mobileTemplate;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}

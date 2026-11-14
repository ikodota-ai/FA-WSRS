package org.dromara.fawrs.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 平台品牌配置（平台级；下发给门店端登录页与"我的"页）
 */
@Data
@Component
@ConfigurationProperties(prefix = "fawrs.brand")
public class FawrsBrandProperties {

    /** 平台名称（门店端展示） */
    private String platformName = "博翔零售快速报销售系统";

    /** 平台 Logo URL（留空则门店端显示文字标） */
    private String logo = "";

    /** 客服电话（展示于门店端"我的"页） */
    private String servicePhone = "";
}

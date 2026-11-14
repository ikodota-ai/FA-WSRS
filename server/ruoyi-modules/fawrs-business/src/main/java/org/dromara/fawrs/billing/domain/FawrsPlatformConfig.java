package org.dromara.fawrs.billing.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台配置（键值；计费默认值/阈值可调范围等）
 */
@Data
@TableName("fawrs_platform_config")
public class FawrsPlatformConfig {

    @TableId
    private String configKey;
    private String configValue;
    private String remark;
    private LocalDateTime updateTime;
}

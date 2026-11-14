package org.dromara.fawrs.erp.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 租户级 ERP 对接配置（批发商后台·ERP 对接页维护；app_secret AES 加密存储）
 */
@Data
@TableName("tenant_erp_config")
public class TenantErpConfig {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 适配器类型（demo=进程内演示厂商 / http=通用 HTTP JSON+HMAC-SHA256） */
    private String erpType;
    private String baseUrl;
    private String appKey;
    /** AppSecret（AES 加密存储，不落明文） */
    private String appSecretEnc;
    /** 启用状态（0启用 1停用） */
    private String status;
    private LocalDateTime lastTestTime;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
